package fr.xephi.authme.datasource.converter;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.security.crypts.HashedPassword;
import org.junit.jupiter.api.Test;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** Checks that the shared converter builder mapping preserves every field and its null behavior. */
class ConverterFieldMappingTest extends AbstractConverterTest {

    private static final UUID UUID_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID UUID_B = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void shouldMapAllCommonFields() {
        HashedPassword password = new HashedPassword("hash-value");

        PlayerAuth auth = AbstractLibrePremiumConverter.buildPlayerAuth("BOB", "Bob", password,
            "1.2.3.4", "bob@example.com", 1_000L, 2_000L, "TOTP", UUID_A.toString(), UUID_B.toString());

        assertEquals("bob", auth.getNickname());
        assertEquals("Bob", auth.getRealName());
        assertSame(password, auth.getPassword());
        assertEquals("1.2.3.4", auth.getLastIp());
        assertEquals("bob@example.com", auth.getEmail());
        assertEquals(1_000L, auth.getRegistrationDate());
        assertEquals(Long.valueOf(2_000L), auth.getLastLogin());
        assertEquals("TOTP", auth.getTotpKey());
        assertEquals(UUID_A, auth.getUuid());
        assertEquals(UUID_B, auth.getPremiumUuid());
    }

    @Test
    void shouldKeepNullFieldsUnset() {
        PlayerAuth auth = AbstractLibrePremiumConverter.buildPlayerAuth("BOB", null,
            new HashedPassword("hash"), null, null, 1_000L, null, null, null, "not-a-uuid");

        assertEquals("Player", auth.getRealName());
        assertNull(auth.getLastIp());
        assertNull(auth.getEmail());
        assertNull(auth.getLastLogin());
        assertNull(auth.getTotpKey());
        assertNull(auth.getUuid());
        assertNull(auth.getPremiumUuid());
    }

    @Test
    void shouldMapLimboAuthColumnsThroughTheSharedHelper() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        given(rs.getString("NICKNAME")).willReturn("Bob");
        given(rs.getString("LOWERCASENICKNAME")).willReturn("bob");
        given(rs.getString("HASH")).willReturn("hashed");
        given(rs.getString("IP")).willReturn("10.0.0.1");
        given(rs.getLong("REGDATE")).willReturn(1_000L);
        given(rs.getLong("LOGINDATE")).willReturn(2_000L);
        given(rs.getString("TOTPTOKEN")).willReturn("secret");
        given(rs.getString("UUID")).willReturn(UUID_A.toString());
        given(rs.getString("PREMIUMUUID")).willReturn(UUID_B.toString());

        PlayerAuth auth = new LimboAuthConverter(mock(DataSource.class)).buildAuth(rs, "bob");

        assertEquals("bob", auth.getNickname());
        assertEquals("Bob", auth.getRealName());
        assertEquals("hashed", auth.getPassword().getHash());
        assertEquals("10.0.0.1", auth.getLastIp());
        assertNull(auth.getEmail());
        assertEquals(1_000L, auth.getRegistrationDate());
        assertEquals(Long.valueOf(2_000L), auth.getLastLogin());
        assertEquals("secret", auth.getTotpKey());
        assertEquals(UUID_A, auth.getUuid());
        assertEquals(UUID_B, auth.getPremiumUuid());
    }

    @Test
    void shouldTreatNonPositiveLimboLoginDateAsNeverLoggedIn() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        given(rs.getString("NICKNAME")).willReturn("Bob");
        given(rs.getString("HASH")).willReturn("hashed");
        given(rs.getLong("REGDATE")).willReturn(1_000L);
        given(rs.getLong("LOGINDATE")).willReturn(0L);

        PlayerAuth auth = new LimboAuthConverter(mock(DataSource.class)).buildAuth(rs, "bob");

        assertNull(auth.getLastLogin());
    }
}
