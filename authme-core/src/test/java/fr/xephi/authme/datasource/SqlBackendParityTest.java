package fr.xephi.authme.datasource;

import com.zaxxer.hikari.HikariDataSource;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.createMySql;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.createPostgres;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.createSqlite;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Parity of the SQL strings that the SQL backends build in the shared {@link AbstractSqlDataSource} base.
 * The strings are compared through the package-private and protected seams of the data sources; no database
 * is contacted. MySQL and PostgreSQL are constructed with a mocked Hikari pool, which is never used.
 */
class SqlBackendParityTest {

    private static Settings settings;

    @BeforeAll
    static void initializeSettings() {
        settings = mockSettings();
        given(settings.getProperty(DatabaseSettings.MYSQL_DATABASE)).willReturn("authme-parity");
        given(settings.getProperty(DatabaseSettings.MYSQL_TABLE)).willReturn("authme");
        given(settings.getProperty(DatabaseSettings.MYSQL_COL_PLAYER_UUID)).willReturn("playerUUID");
        TestHelper.setupLogger();
    }

    @Test
    void shouldShareStatementTextAcrossBackends() {
        SQLite sqlite = createSqlite(settings, null, mock(Connection.class));
        MySQL mysql = createMySql(settings, mock(HikariDataSource.class));
        PostgreSqlDataSource postgres = createPostgres(settings, mock(HikariDataSource.class));

        // Each of these is built once in AbstractSqlDataSource#initSqlStrings and must be identical everywhere
        assertSameSql("findAllSql", sqlite.findAllSql, mysql.findAllSql, postgres.findAllSql);
        assertSameSql("deleteByNameSql", sqlite.deleteByNameSql, mysql.deleteByNameSql, postgres.deleteByNameSql);
        assertSameSql("findLoggedWithEmptyEmailSql", sqlite.findLoggedWithEmptyEmailSql,
            mysql.findLoggedWithEmptyEmailSql, postgres.findLoggedWithEmptyEmailSql);
        assertSameSql("findRecentLoginsSql", sqlite.findRecentLoginsSql,
            mysql.findRecentLoginsSql, postgres.findRecentLoginsSql);
        assertSameSql("updateTotpSql", sqlite.updateTotpSql, mysql.updateTotpSql, postgres.updateTotpSql);
        assertSameSql("enableTotpSql", sqlite.enableTotpSql, mysql.enableTotpSql, postgres.enableTotpSql);
        assertSameSql("findRecordsToPurgeSql", sqlite.getFindRecordsToPurgeSql(),
            mysql.getFindRecordsToPurgeSql(), postgres.getFindRecordsToPurgeSql());
    }

    @Test
    void shouldKeepCaseInsensitiveLookupOnlyInSqlite() {
        SQLite sqlite = createSqlite(settings, null, mock(Connection.class));
        MySQL mysql = createMySql(settings, mock(HikariDataSource.class));
        PostgreSqlDataSource postgres = createPostgres(settings, mock(HikariDataSource.class));

        // SQLite uses an expression index on LOWER(name), so its lookup wraps both sides in LOWER().
        // MySQL/PostgreSQL rely on a case-insensitive collation (the caller lowercases the name) and use a bare
        // equality. The two statements are therefore expected to differ; this test pins that known divergence.
        assertNotEquals(sqlite.getFindAuthSql(), mysql.getFindAuthSql(),
            "findAuthSql is expected to differ: SQLite uses LOWER(name)=LOWER(?)");
        assertTrue(sqlite.getFindAuthSql().contains("LOWER("),
            () -> "SQLite findAuthSql lost its LOWER() expression: " + sqlite.getFindAuthSql());
        assertFalse(mysql.getFindAuthSql().contains("LOWER("),
            () -> "MySQL findAuthSql unexpectedly uses LOWER(): " + mysql.getFindAuthSql());
        assertEquals(mysql.getFindAuthSql(), postgres.getFindAuthSql(),
            () -> "MySQL and PostgreSQL findAuthSql should match: mysql=[" + mysql.getFindAuthSql()
                + "] postgres=[" + postgres.getFindAuthSql() + "]");
    }

    private static void assertSameSql(String name, String sqlite, String mysql, String postgres) {
        assertEquals(sqlite, mysql,
            () -> name + " differs between SQLite and MySQL: sqlite=[" + sqlite + "] mysql=[" + mysql + "]");
        assertEquals(sqlite, postgres,
            () -> name + " differs between SQLite and PostgreSQL: sqlite=[" + sqlite + "] postgres=[" + postgres + "]");
    }
}
