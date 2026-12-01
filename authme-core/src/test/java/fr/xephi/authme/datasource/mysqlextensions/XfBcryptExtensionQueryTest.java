package fr.xephi.authme.datasource.mysqlextensions;

import fr.xephi.authme.datasource.Columns;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.settings.Settings;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.Blob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.OptionalInt;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Queries issued by the xf_user_authenticate extension. The table is keyed by user_id,
 * whatever the id column of the main table is called.
 */
class XfBcryptExtensionQueryTest {

    @Test
    void shouldFilterTheAuthenticateTableByUserId() throws Exception {
        // given
        Settings settings = mockSettings();
        XfBcryptExtension extension = new XfBcryptExtension(settings, new Columns(settings));
        Connection con = mock(Connection.class);
        PreparedStatement pst = mock(PreparedStatement.class);
        when(con.prepareStatement(anyString())).thenReturn(pst);
        when(pst.executeQuery()).thenReturn(mock(ResultSet.class));

        // when
        extension.extendAuth(null, 5, con);

        // then
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(con).prepareStatement(sql.capture());
        assertThat(sql.getValue(), containsString("user_authenticate WHERE user_id=?"));
    }

    @Test
    void shouldUpdatePasswordAndSchemeWithOneStatement() throws Exception {
        // given
        Settings settings = mockSettings();
        XfBcryptExtension extension = new XfBcryptExtension(settings, new Columns(settings));
        Connection con = mock(Connection.class);
        PreparedStatement pst = mock(PreparedStatement.class);
        ResultSet rs = mock(ResultSet.class);
        when(con.prepareStatement(anyString())).thenReturn(pst);
        when(con.createBlob()).thenReturn(mock(Blob.class));
        when(pst.executeQuery()).thenReturn(rs);
        when(rs.next()).thenReturn(true);
        when(rs.getInt(anyString())).thenReturn(5);

        // when
        extension.changePassword("bobby", new HashedPassword("hash", "salt"), con);

        // then: one SELECT for the id and one UPDATE for both columns
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(con, times(2)).prepareStatement(sql.capture());
        assertThat(sql.getAllValues().get(1), containsString("SET data=?, scheme_class=? WHERE user_id=?"));
        verify(pst, times(1)).executeUpdate();
    }

    @Test
    void shouldUseSuppliedIdWithoutReRetrievingIt() throws Exception {
        Settings settings = mockSettings();
        CountingXfBcryptExtension extension = new CountingXfBcryptExtension(settings, new Columns(settings));
        Connection con = mock(Connection.class);
        PreparedStatement pst = mock(PreparedStatement.class);
        when(con.prepareStatement(anyString())).thenReturn(pst);
        when(pst.executeQuery()).thenReturn(mock(ResultSet.class));

        extension.extendAuth(null, 7, con);

        assertThat(extension.idLookups, equalTo(0));
        verify(con, times(1)).prepareStatement(anyString());
        verify(pst).setInt(1, 7);
    }

    @Test
    void shouldStillRetrieveIdForPasswordChanges() throws Exception {
        Settings settings = mockSettings();
        CountingXfBcryptExtension extension = new CountingXfBcryptExtension(settings, new Columns(settings));

        extension.changePassword("bobby", new HashedPassword("hash", "salt"), mock(Connection.class));

        assertThat(extension.idLookups, equalTo(1));
    }

    private static final class CountingXfBcryptExtension extends XfBcryptExtension {

        private int idLookups;

        CountingXfBcryptExtension(Settings settings, Columns col) {
            super(settings, col);
        }

        @Override
        protected OptionalInt retrieveIdFromTable(String name, Connection con) throws SQLException {
            ++idLookups;
            return OptionalInt.empty();
        }
    }
}
