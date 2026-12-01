package fr.xephi.authme.data.auth;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Test for {@link PlayerAuth} and its builder.
 */
class PlayerAuthTest {

    @Test
    void shouldRemoveDatabaseDefaults() {
        // given / when
        PlayerAuth auth = PlayerAuth.builder()
            .name("Bobby")
            .lastLogin(0L)
            .lastIp("127.0.0.1")
            .email("your@email.com")
            .build();

        // then
        assertThat(auth.getNickname(), equalTo("bobby"));
        assertThat(auth.getLastLogin(), nullValue());
        // Note ljacqu 20171020: Although 127.0.0.1 is the default value, we need to keep it because it might
        // legitimately be the resolved IP of a player
        assertThat(auth.getLastIp(), equalTo("127.0.0.1"));
        assertThat(auth.getEmail(), nullValue());
    }

    @Test
    void shouldThrowForMissingName() {
        assertThrows(NullPointerException.class, () -> PlayerAuth.builder()
            .email("test@example.org")
            .groupId(3)
            .build());
    }

    @Test
    void shouldCreatePlayerAuthWithNullValues() {
        // given / when
        PlayerAuth auth = PlayerAuth.builder()
            .name("Charlie")
            .email(null)
            .lastLogin(null)
            .lastIp(null)
            .groupId(19)
            .locPitch(123.004f)
            .build();

        // then
        assertThat(auth.getEmail(), nullValue());
        assertThat(auth.getLastLogin(), nullValue());
        assertThat(auth.getLastIp(), nullValue());
        assertThat(auth.getGroupId(), equalTo(19));
        assertThat(auth.getPitch(), equalTo(123.004f));
    }

    @Test
    void shouldCopyAllFieldsIntoIndependentInstance() {
        // given
        PlayerAuth auth = PlayerAuth.builder()
            .name("Bobby")
            .realName("Bobby")
            .password(new fr.xephi.authme.security.crypts.HashedPassword("hash", "salt"))
            .totpKey("totp")
            .lastIp("1.2.3.4")
            .email("bobby@example.org")
            .groupId(5)
            .lastLogin(123456789L)
            .registrationIp("5.6.7.8")
            .locX(1.1).locY(2.2).locZ(3.3).locWorld("world").locYaw(4.4f).locPitch(5.5f)
            .premiumUuid(null)
            .build();

        // when
        PlayerAuth copy = auth.copy();
        copy.setEmail("copied@example.org");
        copy.setPassword(new fr.xephi.authme.security.crypts.HashedPassword("other"));

        // then
        assertThat(copy, not(sameInstance(auth)));
        assertThat(auth.getEmail(), equalTo("bobby@example.org"));
        assertThat(auth.getPassword().getHash(), equalTo("hash"));
        assertThat(copy.getNickname(), equalTo(auth.getNickname()));
        assertThat(copy.getRealName(), equalTo(auth.getRealName()));
        assertThat(copy.getLastIp(), equalTo(auth.getLastIp()));
        assertThat(copy.getGroupId(), equalTo(auth.getGroupId()));
        assertThat(copy.getLastLogin(), equalTo(auth.getLastLogin()));
        assertThat(copy.getQuitLocX(), equalTo(auth.getQuitLocX()));
        assertThat(copy.getWorld(), equalTo(auth.getWorld()));
        assertThat(copy.getTotpKey(), equalTo(auth.getTotpKey()));
    }

    @Test
    void shouldNotPrintPasswordHashOrSaltInToString() {
        // given
        PlayerAuth auth = PlayerAuth.builder()
            .name("bobby")
            .password(new fr.xephi.authme.security.crypts.HashedPassword("secretHash", "secretSalt"))
            .build();

        // when
        String text = auth.toString();

        // then
        assertThat(text.contains("secretHash"), equalTo(false));
        assertThat(text.contains("secretSalt"), equalTo(false));
        assertThat(PlayerAuth.builder().name("nopass").build().toString().contains("nopass"), equalTo(true));
    }
}
