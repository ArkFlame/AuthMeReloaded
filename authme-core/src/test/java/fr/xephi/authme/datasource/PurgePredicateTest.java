package fr.xephi.authme.datasource;

import org.junit.jupiter.api.Test;

import fr.xephi.authme.data.auth.PlayerAuth;

import java.sql.DatabaseMetaData;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

/** Guards that the purge predicate keeps its columns bare so an index can serve the query. */
class PurgePredicateTest {

    @Test
    void shouldUseNullChecksInsteadOfFunctionWrappedColumns() {
        AbstractSqlDataSource dataSource = new AbstractSqlDataSource() {
            @Override
            public PlayerAuth getAuth(String user) {
                return null;
            }

            @Override
            public List<PlayerAuth> getAllAuths() {
                return Collections.emptyList();
            }

            @Override
            public List<String> getLoggedPlayersWithEmptyMail() {
                return Collections.emptyList();
            }

            @Override
            public Set<String> getRecordsToPurge(long until) {
                return Collections.emptySet();
            }

            @Override
            public void purgeRecords(Collection<String> toPurge) {
                // Not used by this test.
            }

            @Override
            public boolean removeAuth(String user) {
                return false;
            }

            @Override
            public void closeConnection() {
                // Not used by this test.
            }

            @Override
            public DataSourceType getType() {
                return DataSourceType.MYSQL;
            }

            @Override
            public void reload() {
                // Not used by this test.
            }

            @Override
            public List<PlayerAuth> getRecentlyLoggedInPlayers() {
                return Collections.emptyList();
            }

            @Override
            public boolean setTotpKey(String user, String totpKey) {
                return false;
            }

            @Override
            public boolean enableTotpKey(String user, String totpKey) {
                return false;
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
        Columns columns = new Columns(mockSettings());
        dataSource.tableName = "authme";
        dataSource.col = columns;
        dataSource.initSqlStrings("name=?");

        String sql = dataSource.getFindRecordsToPurgeSql();

        assertThat(sql, not(containsString("COALESCE")));
        assertThat(sql, not(containsString("GREATEST")));
        assertThat(sql, not(containsString("MAX")));
        assertThat(sql, containsString(columns.LAST_LOGIN + " IS NULL OR " + columns.LAST_LOGIN + " < ?"));
        assertThat(sql, containsString(columns.REGISTRATION_DATE + " IS NULL OR "
            + columns.REGISTRATION_DATE + " < ?"));
        assertThat(sql.split("\\?", -1).length - 1, equalTo(2));
    }
}
