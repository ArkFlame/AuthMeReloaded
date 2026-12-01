package fr.xephi.authme.datasource;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.loadSqlInitialize;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.silentClose;
import static org.mockito.Mockito.when;

/**
 * Base class for SQL data source integration tests that run against an in-memory H2 database.
 * <p>
 * Holds the settings mock, schema initialization and connection lifecycle shared by the
 * concrete data source implementations; subclasses only select the data source to test.
 */
abstract class AbstractH2DataSourceIntegrationTest extends AbstractDataSourceIntegrationTest {

    /** Mock of a settings instance. */
    private static Settings settings;
    /** SQL statement to execute before running a test. */
    private static String sqlInitialize;
    /** Connection to the H2 test database. */
    private HikariDataSource hikariSource;
    /** Supplies a distinct in-memory database name for every test class and method. */
    private static final AtomicInteger DATABASE_COUNTER = new AtomicInteger();

    @BeforeAll
    static void initializeSettings() throws IOException, ClassNotFoundException {
        // Check that we have an H2 driver
        Class.forName("org.h2.jdbcx.JdbcDataSource");

        settings = mockSettings();
        setProperty(settings, DatabaseSettings.MYSQL_DATABASE, "h2_test");
        setProperty(settings, DatabaseSettings.MYSQL_TABLE, "authme");
        TestHelper.setRealLogger();

        sqlInitialize = loadSqlInitialize();
    }

    @BeforeEach
    void initializeConnectionAndTable() throws SQLException {
        HikariConfig config = new HikariConfig();
        config.setDataSourceClassName("org.h2.jdbcx.JdbcDataSource");
        config.setConnectionTestQuery("VALUES 1");
        // Note "ignorecase=true": H2 does not support `COLLATE NOCASE` for case-insensitive equals queries.
        // MySQL is by default case-insensitive so this is OK to make as an assumption.
        String databaseName = getClass().getSimpleName() + "_" + DATABASE_COUNTER.incrementAndGet();
        config.addDataSourceProperty("URL",
            "jdbc:h2:mem:" + databaseName + ";ignorecase=true;DB_CLOSE_DELAY=-1");
        config.addDataSourceProperty("user", "sa");
        config.addDataSourceProperty("password", "sa");
        HikariDataSource ds = new HikariDataSource(config);
        Connection connection = ds.getConnection();

        try (Statement st = connection.createStatement()) {
            st.execute("DROP TABLE IF EXISTS authme");
            st.execute(sqlInitialize);
        }
        hikariSource = ds;
    }

    @AfterEach
    void closeConnection() {
        silentClose(hikariSource);
    }

    @Override
    protected DataSource getDataSource(String saltColumn) {
        when(settings.getProperty(DatabaseSettings.MYSQL_COL_SALT)).thenReturn(saltColumn);
        return createDataSource(settings, hikariSource);
    }

    /** Creates the data source under test with the shared settings and connection. */
    protected abstract DataSource createDataSource(Settings settings, HikariDataSource hikariSource);
}
