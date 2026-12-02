package fr.xephi.authme.datasource;

import com.zaxxer.hikari.HikariDataSource;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.mysqlextensions.MySqlExtension;
import fr.xephi.authme.settings.Settings;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Integration test for {@link MySQL}.
 */
class MySqlIntegrationTest extends AbstractH2DataSourceIntegrationTest {

    @Override
    protected DataSource createDataSource(Settings settings, HikariDataSource hikariSource) {
        return SqlDataSourceTestUtil.createMySql(settings, hikariSource);
    }

    @Test
    void shouldInsertBatchOnOneConnectionAndExtendEachAuth() throws SQLException {
        MySQL mySql = (MySQL) getDataSource("salt");
        MySqlExtension extension = mock(MySqlExtension.class);
        mySql.sqlExtension = extension;
        PlayerAuth first = PlayerAuth.builder().name("batchFirst").password("hash1", "salt1")
            .lastIp("10.1.0.1").locWorld("nether").build();
        PlayerAuth second = PlayerAuth.builder().name("batchSecond").password("hash2", "salt2")
            .lastIp("10.1.0.2").build();

        boolean saved = mySql.saveAuthBatch(Arrays.asList(first, second));

        assertThat(saved, equalTo(true));
        assertThat(mySql.getAuth("batchfirst"), notNullValue());
        assertThat(mySql.getAuth("batchsecond"), notNullValue());
        ArgumentCaptor<Connection> connections = ArgumentCaptor.forClass(Connection.class);
        verify(extension, org.mockito.Mockito.times(2)).saveAuth(any(PlayerAuth.class), connections.capture());
        List<Connection> captured = connections.getAllValues();
        assertThat(captured.get(1), sameInstance(captured.get(0)));
    }

    @Test
    void shouldRollBackWhenExtensionFails() throws SQLException {
        MySQL mySql = (MySQL) getDataSource("salt");
        MySqlExtension extension = mock(MySqlExtension.class);
        doThrow(new SQLException("extension failure")).when(extension).saveAuth(any(PlayerAuth.class), any());
        mySql.sqlExtension = extension;
        PlayerAuth first = PlayerAuth.builder().name("rolledBack").password("hash", "salt").build();

        boolean saved = mySql.saveAuthBatch(Arrays.asList(first));

        assertThat(saved, equalTo(false));
        assertThat(mySql.getAuth("rolledback"), equalTo(null));
    }
}
