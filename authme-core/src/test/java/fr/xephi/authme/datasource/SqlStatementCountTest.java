package fr.xephi.authme.datasource;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.loadSqlInitialize;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.silentClose;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;

/**
 * Counts the SQL statements that each {@link SQLite} operation executes on the connection, by wrapping the
 * JDBC connection in a {@link Proxy}. Only statements that were actually executed (including ones that failed)
 * are counted; JDBC transaction calls such as setAutoCommit, commit and rollback are tracked separately.
 *
 * <p>The exact numbers were derived from reading the code paths, not from a recorded run. Every assertion message
 * prints the real count and the SQL that was issued, so a wrong expectation shows up as a concrete diff.
 */
class SqlStatementCountTest {

    /** Collection of SQL statements to execute for initialization of a test database. */
    private static String[] sqlInitialize;
    private static Settings settings;

    private Connection rawConnection;
    private CountingConnection counter;
    private SQLite sqlite;

    @BeforeAll
    static void initializeSettings() throws IOException, ClassNotFoundException {
        Class.forName("org.sqlite.JDBC");
        settings = mockSettings();
        given(settings.getProperty(DatabaseSettings.MYSQL_DATABASE)).willReturn("sqlite-test");
        given(settings.getProperty(DatabaseSettings.MYSQL_TABLE)).willReturn("authme");
        given(settings.getProperty(DatabaseSettings.MYSQL_COL_PLAYER_UUID)).willReturn("playerUUID");
        TestHelper.setupLogger();
        // SQLite accepts one statement per execute() call, so split the script the same way the integration test does
        sqlInitialize = loadSqlInitialize().split(";(\\r?)\\n");
    }

    @BeforeEach
    void initializeDatabase() throws SQLException {
        rawConnection = DriverManager.getConnection("jdbc:sqlite::memory:");
        try (Statement st = rawConnection.createStatement()) {
            st.execute("DROP TABLE IF EXISTS authme");
            for (String statement : sqlInitialize) {
                st.execute(statement);
            }
        }
        counter = new CountingConnection();
        sqlite = new SQLite(settings, null, counter.wrap(rawConnection));
        // Seed one account through the data source so the operations below have a row to act on
        sqlite.saveAuth(seedAuth());
        counter.reset();
    }

    @AfterEach
    void closeConnection() {
        silentClose(rawConnection);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("operations")
    void shouldIssueExpectedNumberOfStatements(String name, Operation operation, int expectedStatements) throws Exception {
        operation.run(sqlite);

        assertEquals(expectedStatements, counter.executedCount(),
            () -> name + ": expected " + expectedStatements + " executed statement(s) but counted "
                + counter.executedCount() + ". Issued SQL: " + counter.describe());
    }

    @Test
    void shouldCountNoStatementsForEmptyPurgeBatch() throws Exception {
        sqlite.purgeRecords(Collections.<String>emptyList());

        assertEquals(0, counter.executedCount(),
            () -> "purgeRecords(empty): expected 0 statements but counted " + counter.executedCount()
                + ". Issued SQL: " + counter.describe());
    }

    @Test
    void shouldIssueOnlyTransactionControlAroundPurgeBatch() throws Exception {
        sqlite.purgeRecords(Collections.singletonList("Name"));

        // The batch is one prepared DELETE executed as one JDBC batch, wrapped in a commit (autocommit is restored)
        assertEquals(1, counter.executedCount(),
            () -> "purgeRecords(1 name): expected 1 batch execution but counted " + counter.executedCount()
                + ". Issued SQL: " + counter.describe());
        assertEquals(1, counter.commitCount(),
            () -> "purgeRecords(1 name): expected 1 commit but counted " + counter.commitCount());
        assertTrue(counter.describe().contains("DELETE"),
            () -> "purgeRecords(1 name): expected a DELETE statement but issued: " + counter.describe());
    }

    /** Builds the operations under test; each entry is {name, action, expected executed statements}. */
    static Stream<Arguments> operations() {
        return Stream.of(
            Arguments.of("saveAuth", (Operation) s -> s.saveAuth(newAuth("other")), 1),
            Arguments.of("updateSession", (Operation) s -> s.updateSession(sessionAuth()), 1),
            Arguments.of("updatePassword(auth)", (Operation) s -> s.updatePassword(sessionAuth()), 1),
            Arguments.of("updatePassword(name, hash)",
                (Operation) s -> s.updatePassword("name", new HashedPassword("hash2", "salt2")), 1),
            Arguments.of("updateOnQuit(no world)", (Operation) s -> s.updateOnQuit(sessionAuth()), 1),
            Arguments.of("updateOnQuit(with world)", (Operation) s -> s.updateOnQuit(questAuth()), 1),
            Arguments.of("updateQuitLoc", (Operation) s -> s.updateQuitLoc(questAuth()), 1),
            Arguments.of("updateEmail", (Operation) s -> s.updateEmail(sessionAuth()), 1),
            Arguments.of("updateRealName", (Operation) s -> s.updateRealName("name", "Other"), 1),
            Arguments.of("getAuth", (Operation) s -> s.getAuth("name"), 1),
            Arguments.of("isAuthAvailable", (Operation) s -> s.isAuthAvailable("name"), 1),
            Arguments.of("getPassword", (Operation) s -> s.getPassword("name"), 1),
            Arguments.of("getEmail", (Operation) s -> s.getEmail("name"), 1),
            Arguments.of("getAllAuthsByIp", (Operation) s -> s.getAllAuthsByIp("1.2.3.4"), 1),
            Arguments.of("countAuthsByEmail", (Operation) s -> s.countAuthsByEmail("mail@example.com"), 1),
            Arguments.of("setLogged", (Operation) s -> s.setLogged("name"), 1),
            Arguments.of("setUnlogged", (Operation) s -> s.setUnlogged("name"), 1),
            Arguments.of("isLogged", (Operation) s -> s.isLogged("name"), 1),
            Arguments.of("grantSession", (Operation) s -> s.grantSession("name"), 1),
            Arguments.of("revokeSession", (Operation) s -> s.revokeSession("name"), 1),
            Arguments.of("hasSession", (Operation) s -> s.hasSession("name"), 1),
            Arguments.of("purgeLogged", (Operation) s -> s.purgeLogged(), 1),
            Arguments.of("getAccountsRegistered", (Operation) s -> s.getAccountsRegistered(), 1),
            Arguments.of("getAllAuths", (Operation) s -> s.getAllAuths(), 1),
            Arguments.of("getRecentlyLoggedInPlayers", (Operation) s -> s.getRecentlyLoggedInPlayers(), 1),
            Arguments.of("getLoggedPlayersWithEmptyMail",
                (Operation) s -> s.getLoggedPlayersWithEmptyMail(), 1),
            Arguments.of("getRecordsToPurge", (Operation) s -> s.getRecordsToPurge(Long.MAX_VALUE), 1),
            Arguments.of("removeAuth", (Operation) s -> s.removeAuth("name"), 1),
            Arguments.of("setTotpKey", (Operation) s -> s.setTotpKey("name", "KEY"), 1),
            Arguments.of("enableTotpKey", (Operation) s -> s.enableTotpKey("name", "KEY"), 1)
        );
    }

    private static PlayerAuth seedAuth() {
        return PlayerAuth.builder().name("name").realName("Name").lastIp("1.2.3.4").email("mail@example.com")
            .password("hash", "salt").build();
    }

    private static PlayerAuth sessionAuth() {
        return PlayerAuth.builder().name("name").realName("Name").lastIp("1.2.3.4").lastLogin(1000L)
            .password("hash", "salt").email("mail@example.com").build();
    }

    private static PlayerAuth questAuth() {
        return PlayerAuth.builder().name("name").realName("Name").lastIp("1.2.3.4").lastLogin(1000L)
            .locWorld("world").locX(1).locY(2).locZ(3).locYaw(4).locPitch(5)
            .password("hash", "salt").email("mail@example.com").build();
    }

    private static PlayerAuth newAuth(String name) {
        return PlayerAuth.builder().name(name).realName("Other").lastIp("5.6.7.8").password("h", "s").build();
    }

    /** A single data source operation under test. */
    @FunctionalInterface
    interface Operation {
        void run(SQLite sqlite) throws Exception;
    }

    /**
     * Connection wrapper which records every statement executed through it. Statements created via
     * {@link Connection#prepareStatement(String)} report their SQL; {@link Statement#execute(String)}-style
     * calls report the SQL passed as argument.
     */
    static final class CountingConnection {

        private final List<String> executedSql = new ArrayList<>();
        private int commits;

        Connection wrap(Connection target) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return invoke(method, target, args);
                    }
                    switch (method.getName()) {
                        case "prepareStatement":
                            return wrapStatement(invoke(method, target, args), PreparedStatement.class,
                                (String) args[0]);
                        case "createStatement":
                            return wrapStatement(invoke(method, target, args), Statement.class, null);
                        case "commit":
                            commits++;
                            return invoke(method, target, args);
                        default:
                            return invoke(method, target, args);
                    }
                });
        }

        private Object wrapStatement(Object target, Class<?> type, String preparedSql) {
            return Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return invoke(method, target, args);
                    }
                    if (method.getName().startsWith("execute")) {
                        boolean hasSqlArgument = args != null && args.length > 0 && args[0] instanceof String;
                        executedSql.add(hasSqlArgument ? (String) args[0] : preparedSql);
                    }
                    return invoke(method, target, args);
                });
        }

        private static Object invoke(Method method, Object target, Object[] args) throws Throwable {
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }

        void reset() {
            executedSql.clear();
            commits = 0;
        }

        int executedCount() {
            return executedSql.size();
        }

        int commitCount() {
            return commits;
        }

        String describe() {
            return executedSql.isEmpty() ? "[none]" : String.join(" | ", executedSql);
        }
    }
}
