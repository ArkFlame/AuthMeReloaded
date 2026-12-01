package fr.xephi.authme.datasource;

import com.zaxxer.hikari.HikariDataSource;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.datasource.mysqlextensions.MySqlExtension;
import fr.xephi.authme.datasource.mysqlextensions.MySqlExtensionsFactory;
import fr.xephi.authme.settings.Settings;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.mockito.ArgumentCaptor;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Test util for the SQL data sources.
 */
public final class SqlDataSourceTestUtil {

    /** Lock name shared by every test that changes the JVM default locale. */
    public static final String DEFAULT_LOCALE_RESOURCE = "jvm.default-locale";

    private SqlDataSourceTestUtil() {
    }

    /** Creates a Settings mock prefilled with default values for all properties. */
    public static Settings mockSettings() {
        Settings settings = mock(Settings.class);
        TestHelper.returnDefaultsForAllProperties(settings);
        return settings;
    }

    /** Reads the shared SQL script used to initialize in-memory test databases. */
    public static String loadSqlInitialize() throws IOException {
        Path sqlInitFile = TestHelper.getJarPath(TestHelper.PROJECT_ROOT + "datasource/sql-initialize.sql");
        return new String(Files.readAllBytes(sqlInitFile));
    }

    /** Action that may throw a checked exception, for use with locale-scoped test setup. */
    @FunctionalInterface
    public interface ThrowingAction {
        void run() throws Exception;
    }

    /** Runs the given action with an Arabic-Indic-digit locale as the JVM default, then restores it. */
    @ResourceLock(DEFAULT_LOCALE_RESOURCE)
    public static void withArabicLocale(ThrowingAction action) throws Exception {
        Locale previous = Locale.getDefault();
        Locale.setDefault(new Locale("ar", "SA", "u-nu-arab"));
        try {
            action.run();
        } finally {
            Locale.setDefault(previous);
        }
    }

    /** Asserts that setup executed a registration-date UPDATE using ASCII digits. */
    public static void assertTimestampUsesAsciiDigits(Statement statement) throws SQLException {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(statement, atLeastOnce()).executeUpdate(sql.capture());
        String update = sql.getAllValues().stream()
            .filter(value -> value.startsWith("UPDATE "))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("No registration date UPDATE was executed"));
        assertThat(update, matchesPattern("UPDATE authme SET \\w+ = [0-9]+;"));
    }

    public static MySQL createMySql(Settings settings, HikariDataSource hikariDataSource) {
        return new MySQL(settings, hikariDataSource, mockExtensionsFactory());
    }

    public static PostgreSqlDataSource createPostgres(Settings settings, HikariDataSource hikariDataSource) {
        return new PostgreSqlDataSource(settings, hikariDataSource, mockExtensionsFactory());
    }

    static HikariDataSource mockHikariDataSource(Connection connection) throws java.sql.SQLException {
        HikariDataSource hikariDataSource = mock(HikariDataSource.class);
        given(hikariDataSource.getConnection()).willReturn(connection);
        return hikariDataSource;
    }

    static MySqlExtensionsFactory mockExtensionsFactory() {
        MySqlExtensionsFactory extensionsFactory = mock(MySqlExtensionsFactory.class);
        given(extensionsFactory.buildExtension(any())).willReturn(mock(MySqlExtension.class));
        return extensionsFactory;
    }

    /** Closes a test resource, asserting that closing completes without an exception. */
    static void silentClose(AutoCloseable closeable) {
        if (closeable != null) {
            assertDoesNotThrow(closeable::close);
        }
    }

    /**
     * Creates a SQLite implementation for testing purposes. Methods are overridden so the
     * provided connection is never overridden.
     *
     * @param settings settings instance
     * @param dataFolder data folder
     * @param connection connection to use
     * @return the created SQLite instance
     */
    public static SQLite createSqlite(Settings settings, File dataFolder, Connection connection) {
        return new SQLite(settings, dataFolder, connection) {
            // Override reload() so it doesn't run SQLite#connect, since we're given a specific Connection to use
            @Override
            public void reload() {
                try {
                    this.setup();
                    this.migrateIfNeeded();
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
            }

            @Override
            protected void connect() {
                // noop
            }
        };
    }
}
