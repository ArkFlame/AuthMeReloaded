package fr.xephi.authme.datasource;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.hamcrest.MockitoHamcrest.argThat;

/**
 * Checks that index migration is idempotent and that the indexed queries actually use the indexes.
 * Uses an in-memory H2 database; no external database is needed.
 */
class SqlDataSourceIndexMigrationTest {

    private Connection connection;
    private AbstractSqlDataSource dataSource;
    private Columns col;
    private Logger logger;
    private ConsoleLogger consoleLogger;

    @BeforeEach
    void createTable() throws SQLException {
        logger = TestHelper.setupLogger();
        consoleLogger = ConsoleLoggerFactory.get(getClass());
        connection = DriverManager.getConnection("jdbc:h2:mem:index_migration;DB_CLOSE_DELAY=0", "sa", "sa");
        col = new Columns(mockSettings());
        dataSource = mock(AbstractSqlDataSource.class, Answers.CALLS_REAL_METHODS);
        dataSource.tableName = "authme";
        dataSource.col = col;

        try (Statement st = connection.createStatement()) {
            st.execute("DROP TABLE IF EXISTS authme");
            st.execute("CREATE TABLE authme (" + col.ID + " INT PRIMARY KEY, "
                + col.NAME + " VARCHAR(255) NOT NULL UNIQUE, "
                + col.LAST_IP + " VARCHAR(40), " + col.LAST_LOGIN + " BIGINT, "
                + col.EMAIL + " VARCHAR(255), " + col.IS_LOGGED + " INT, "
                + col.PREMIUM_UUID + " VARCHAR(36), " + col.REGISTRATION_DATE + " BIGINT)");
        }
    }

    @AfterEach
    void closeConnection() throws SQLException {
        connection.close();
    }

    @Test
    void shouldCreateEachIndexOnlyOnceWhenMigratingRepeatedly() throws SQLException {
        assertThat(indexNamesFor(col.LAST_IP), empty());

        try (Statement st = connection.createStatement()) {
            dataSource.ensureIndexes(connection.getMetaData(), st, null, consoleLogger);
            dataSource.ensureIndexes(connection.getMetaData(), st, null, consoleLogger);
        }

        assertThat(indexNamesFor(col.LAST_IP), hasSize(1));
        assertThat(indexNamesFor(col.LAST_LOGIN), hasSize(1));
        assertThat(indexNamesFor(col.EMAIL), hasSize(1));
        assertThat(indexNamesFor(col.IS_LOGGED), hasSize(1));
        assertThat(indexNamesFor(col.PREMIUM_UUID), hasSize(1));
        assertThat(indexNamesFor(col.REGISTRATION_DATE), hasSize(1));
    }

    @Test
    void shouldUseIndexesForFilteredAndSortedQueries() throws SQLException {
        try (Statement st = connection.createStatement()) {
            dataSource.ensureIndexes(connection.getMetaData(), st, null, consoleLogger);
        }

        assertThat(explain("SELECT " + col.NAME + " FROM authme WHERE " + col.LAST_IP + " = '1.2.3.4'")
            .toLowerCase(Locale.ROOT), containsString("idx_authme_" + col.LAST_IP.toLowerCase(Locale.ROOT)));
        assertThat(explain("SELECT " + col.NAME + " FROM authme ORDER BY " + col.LAST_LOGIN + " DESC LIMIT 10")
            .toLowerCase(Locale.ROOT), containsString("idx_authme_" + col.LAST_LOGIN.toLowerCase(Locale.ROOT)));
        // The daily purge filters on the registration date, so that half of its predicate needs an index.
        assertThat(explain("SELECT " + col.NAME + " FROM authme WHERE " + col.REGISTRATION_DATE + " < 1")
            .toLowerCase(Locale.ROOT),
            containsString("idx_authme_" + col.REGISTRATION_DATE.toLowerCase(Locale.ROOT)));
    }

    @Test
    void shouldKeepCreatingOtherIndexesWhenOneFails() throws SQLException {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet noIndexes = mock(ResultSet.class);
        given(noIndexes.next()).willReturn(false);
        given(metaData.getIndexInfo(any(), any(), anyString(), anyBoolean(), anyBoolean())).willReturn(noIndexes);
        Statement statement = mock(Statement.class);
        willThrow(new SQLException("index already used by another name"))
            .given(statement).executeUpdate("CREATE INDEX idx_authme_" + col.EMAIL + " ON authme (" + col.EMAIL + ")");

        dataSource.ensureIndexes(metaData, statement, null, consoleLogger);

        verify(statement, times(6)).executeUpdate(anyString());
        verify(logger).warning(argThat(containsString("Could not index column '" + col.EMAIL + "'")));
    }

    @Test
    void shouldReadIndexMetadataOnceForAllColumns() throws SQLException {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet noIndexes = mock(ResultSet.class);
        given(noIndexes.next()).willReturn(false);
        given(metaData.getIndexInfo(any(), any(), anyString(), anyBoolean(), anyBoolean())).willReturn(noIndexes);
        Statement statement = mock(Statement.class);

        dataSource.ensureIndexes(metaData, statement, null, consoleLogger);

        verify(metaData, times(1)).getIndexInfo(any(), any(), anyString(), anyBoolean(), anyBoolean());
        verify(statement, times(6)).executeUpdate(anyString());
    }

    private Set<String> indexNamesFor(String column) throws SQLException {
        Set<String> names = new HashSet<>();
        try (ResultSet rs = connection.getMetaData().getIndexInfo(null, null, "AUTHME", false, false)) {
            while (rs.next()) {
                if (column.equalsIgnoreCase(rs.getString("COLUMN_NAME"))) {
                    names.add(rs.getString("INDEX_NAME"));
                }
            }
        }
        return names;
    }

    private String explain(String query) throws SQLException {
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("EXPLAIN " + query)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
