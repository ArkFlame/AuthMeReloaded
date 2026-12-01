package fr.xephi.authme.datasource;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.mysqlextensions.MySqlExtension;
import fr.xephi.authme.settings.Settings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.logging.Logger;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * A failing extension lookup must not expose an auth with a stale password from the main table.
 */
class HikariExtensionFailureTest {

    private static Logger logger;

    @BeforeAll
    static void setupLogger() {
        logger = TestHelper.setupLogger();
    }

    @Test
    void shouldRejectAuthWhenExtensionLookupFails() throws SQLException {
        Fixture fixture = new Fixture();

        PlayerAuth auth = fixture.dataSource.getAuth("Bobby");

        assertThat(auth, nullValue());
        verify(logger, atLeastOnce()).warning(argThat((String message) -> message.contains("bobby")));
    }

    @Test
    void shouldNotListPartialAuthWhenExtensionLookupFails() throws SQLException {
        Fixture fixture = new Fixture();

        List<PlayerAuth> auths = fixture.dataSource.getAllAuths();

        assertThat(auths, is(empty()));
        verify(logger, atLeastOnce()).warning(argThat((String message) -> message.contains("bobby")));
    }

    private static final class Fixture {
        private final AbstractHikariSqlDataSource dataSource;

        Fixture() throws SQLException {
            Settings settings = mockSettings();

            Connection connection = mock(Connection.class);
            PreparedStatement statement = mock(PreparedStatement.class);
            ResultSet resultSet = mock(ResultSet.class);
            given(connection.prepareStatement(anyString())).willReturn(statement);
            given(statement.executeQuery()).willReturn(resultSet);
            given(resultSet.next()).willReturn(true, false);
            given(resultSet.getString(anyString())).willReturn("bobby");

            MySqlExtension extension = mock(MySqlExtension.class);
            doThrow(new SQLException("extension table unavailable"))
                .when(extension).extendAuth(any(PlayerAuth.class), anyInt(), any(Connection.class));
            doThrow(new SQLException("extension table unavailable"))
                .when(extension).extendAuths(anyMap(), any(Connection.class));

            dataSource = new AbstractHikariSqlDataSource() {
                @Override
                public Connection getConnection() {
                    return connection;
                }

                @Override
                public DataSourceType getType() {
                    return DataSourceType.MYSQL;
                }

                @Override
                public void reload() {
                    // Not used by these tests.
                }

                @Override
                protected boolean isColumnMissing(DatabaseMetaData metaData, String columnName) {
                    return false;
                }

                @Override
                String getJdbcUrl(String host, String port, String database) {
                    return "";
                }
            };
            dataSource.tableName = "authme";
            dataSource.col = new Columns(settings);
            dataSource.columnOthers = Collections.emptyList();
            dataSource.sqlExtension = extension;
            dataSource.initSqlStrings("name=?");
        }
    }
}
