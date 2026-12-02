package fr.xephi.authme.datasource;

import ch.jalu.datasourcecolumns.data.DataSourceValue;
import com.google.common.annotations.VisibleForTesting;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.columnshandler.AuthMeColumnsHandler;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;

import java.io.File;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static fr.xephi.authme.datasource.SqlDataSourceUtils.logSqlException;

/**
 * SQLite data source.
 */
@SuppressWarnings({"checkstyle:AbbreviationAsWordInName"}) // Justification: Class name cannot be changed anymore
public class SQLite extends AbstractSqlDataSource {

    /** Milliseconds a connection waits for a lock held by another SQLite connection before giving up. */
    private static final int BUSY_TIMEOUT_MILLIS = 5000;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(SQLite.class);
    private final Settings settings;
    private final File dataFolder;
    private final String database;
    private Connection con;
    /** Dedicated read-only connection for point lookups; equals {@link #con} when one connection is supplied. */
    private volatile Connection readCon;
    /** Dedicated read-only connection for bulk scans, so a long scan cannot block point lookups. */
    private volatile Connection scanCon;
    private volatile AuthMeColumnsHandler readColumnsHandler;
    private volatile boolean dedicatedConnections;
    private final Object readLock = new Object();
    private final Object scanLock = new Object();

    /**
     * Constructor for SQLite.
     *
     * @param settings The settings instance
     * @param dataFolder The data folder
     *
     * @throws SQLException when initialization of a SQL datasource failed
     */
    public SQLite(Settings settings, File dataFolder) throws SQLException {
        this.settings = settings;
        this.dataFolder = dataFolder;
        this.database = settings.getProperty(DatabaseSettings.MYSQL_DATABASE);
        this.tableName = settings.getProperty(DatabaseSettings.MYSQL_TABLE);
        this.col = new Columns(settings);
        initSqlStrings("LOWER(" + col.NAME + ")=LOWER(?)");

        boolean initialized = false;
        try {
            this.connect();
            this.setup();
            this.migrateIfNeeded();
            initialized = true;
        } catch (Exception ex) {
            logger.logException("Error during SQLite initialization:", ex);
            throw ex;
        } finally {
            // A failed setup or migration must not leave the freshly opened connection behind.
            if (!initialized) {
                closeConnection();
            }
        }
    }

    @VisibleForTesting
    SQLite(Settings settings, File dataFolder, Connection connection) {
        this.settings = settings;
        this.dataFolder = dataFolder;
        this.database = settings.getProperty(DatabaseSettings.MYSQL_DATABASE);
        this.tableName = settings.getProperty(DatabaseSettings.MYSQL_TABLE);
        this.col = new Columns(settings);
        initSqlStrings("LOWER(" + col.NAME + ")=LOWER(?)");
        this.con = connection;
        this.columnsHandler = AuthMeColumnsHandler.createForSqlite(con, settings);
        // A supplied connection is typically an in-memory database, which cannot be shared across connections.
        // Reads fall back to the single connection and keep serializing on this instance's monitor.
        this.readCon = connection;
        this.scanCon = connection;
        this.readColumnsHandler = this.columnsHandler;
        this.dedicatedConnections = false;
    }

    /**
     * Initializes the connection to the SQLite database.
     *
     * @throws SQLException when an SQL error occurs while connecting
     */
    protected void connect() throws SQLException {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Failed to load SQLite JDBC class", e);
        }

        logger.debug("SQLite driver loaded");
        String url = this.getJdbcUrl(this.dataFolder.getAbsolutePath(), "", this.database);
        this.con = DriverManager.getConnection(url);
        configureConnection(con, false);
        this.columnsHandler = AuthMeColumnsHandler.createForSqlite(con, settings);
        // File-backed databases allow several connections. Point lookups and bulk scans each get their own
        // read-only connection so neither waits for the other, while all writes stay on the main connection.
        // WAL is deliberately not enabled: the legacy migration copies only the .db file as its backup, so a
        // side-file journal could make that backup incomplete. A busy timeout covers transient writer locks.
        this.readCon = openReadConnection(url);
        this.readColumnsHandler = AuthMeColumnsHandler.createForSqlite(readCon, settings);
        this.scanCon = openReadConnection(url);
        this.dedicatedConnections = true;
    }

    private Connection openReadConnection(String url) throws SQLException {
        Connection connection = DriverManager.getConnection(url);
        try {
            configureConnection(connection, true);
        } catch (SQLException ex) {
            connection.close();
            throw ex;
        }
        return connection;
    }

    private static void configureConnection(Connection connection, boolean readOnly) throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA busy_timeout=" + BUSY_TIMEOUT_MILLIS);
            if (readOnly) {
                // Enforce the read-only contract of the auxiliary connections at the driver level.
                st.execute("PRAGMA query_only=1");
            }
        }
    }

    /**
     * Creates the table if necessary, or adds any missing columns to the table.
     *
     * @throws SQLException when an SQL error occurs while initializing the database
     */
    @VisibleForTesting
    protected void setup() throws SQLException {
        // SQLite supports transactional DDL, so a failed setup leaves the previous schema intact.
        try (Statement st = con.createStatement()) {
            SqlDataSourceUtils.runInTransaction(con, () -> createOrUpdateSchema(st));
        }
        logger.info("SQLite Setup finished");
    }

    @SuppressWarnings("checkstyle:CyclomaticComplexity")
    private void createOrUpdateSchema(Statement st) throws SQLException {
        // Note: cannot add unique fields later on in SQLite, so we add it on initialization
        st.executeUpdate("CREATE TABLE IF NOT EXISTS " + tableName + " ("
            + col.ID + " INTEGER AUTO_INCREMENT, "
            + col.NAME + " VARCHAR(255) NOT NULL UNIQUE, "
            + "CONSTRAINT table_const_prim PRIMARY KEY (" + col.ID + "));");

        DatabaseMetaData md = con.getMetaData();

        addColumnIfAbsent(md, st, col.REAL_NAME, "VARCHAR(255) NOT NULL DEFAULT 'Player';");
        addColumnIfAbsent(md, st, col.PASSWORD, "VARCHAR(255) NOT NULL DEFAULT '';");

        if (!col.SALT.isEmpty()) {
            addColumnIfAbsent(md, st, col.SALT, "VARCHAR(255);");
        }

        addColumnIfAbsent(md, st, col.LAST_IP, "VARCHAR(40);");
        addColumnIfAbsent(md, st, col.LAST_LOGIN, "TIMESTAMP;");
        addColumnIfAbsent(md, st, col.REGISTRATION_IP, "VARCHAR(40);");

        // Create the registration date column and set existing entries to the current timestamp
        // to avoid issues with purging, where entries with 0 / NULL might get purged on startup
        if (isColumnMissing(md, col.REGISTRATION_DATE)) {
            addColumn(st, col.REGISTRATION_DATE, "TIMESTAMP NOT NULL DEFAULT '0';");
            // Use the timestamp from Java to avoid timezone issues in case JVM and database are out of sync
            long currentTimestamp = System.currentTimeMillis();
            int updatedRows = st.executeUpdate(String.format(Locale.ROOT, "UPDATE %s SET %s = %d;",
                tableName, col.REGISTRATION_DATE, currentTimestamp));
            logger.info("Created column '" + col.REGISTRATION_DATE + "' and set the current timestamp, "
                + currentTimestamp + ", to all " + updatedRows + " rows");
        }

        if (isColumnMissing(md, col.LASTLOC_X)) {
            addColumn(st, col.LASTLOC_X, "DOUBLE NOT NULL DEFAULT '0.0';");
            addColumn(st, col.LASTLOC_Y, "DOUBLE NOT NULL DEFAULT '0.0';");
            addColumn(st, col.LASTLOC_Z, "DOUBLE NOT NULL DEFAULT '0.0';");
        }

        addColumnIfAbsent(md, st, col.LASTLOC_WORLD, "VARCHAR(255) NOT NULL DEFAULT 'world';");
        addColumnIfAbsent(md, st, col.LASTLOC_YAW, "FLOAT;");
        addColumnIfAbsent(md, st, col.LASTLOC_PITCH, "FLOAT;");
        addColumnIfAbsent(md, st, col.EMAIL, "VARCHAR(255);");
        addColumnIfAbsent(md, st, col.IS_LOGGED, "INT NOT NULL DEFAULT '0';");
        addColumnIfAbsent(md, st, col.HAS_SESSION, "INT NOT NULL DEFAULT '0';");
        addColumnIfAbsent(md, st, col.TOTP_KEY, "VARCHAR(32);");

        addUuidColumnsIfAbsent(md, st);
        ensureIndexes(md, st, null, logger);
        // SQLite looks up emails with `email = ? COLLATE NOCASE`, which cannot use an index created with
        // the default BINARY collation. Drop the legacy BINARY index and recreate it under a versioned
        // NOCASE name: CREATE INDEX IF NOT EXISTS would otherwise keep the useless BINARY index.
        st.executeUpdate("DROP INDEX IF EXISTS idx_" + tableName + "_" + col.EMAIL);
        st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_" + tableName + "_" + col.EMAIL + "_nocase ON "
            + tableName + " (" + col.EMAIL + " COLLATE NOCASE)");

        // SQLite auth lookups use LOWER(name)=LOWER(?), which cannot use the UNIQUE index on the raw column.
        // CREATE INDEX IF NOT EXISTS keeps this expression index idempotent on every startup.
        st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_" + tableName + "_" + col.NAME + "_lower ON "
            + tableName + " (LOWER(" + col.NAME + "))");
    }

    /**
     * Migrates the database if necessary. See {@link SqLiteMigrater} for details.
     */
    @VisibleForTesting
    void migrateIfNeeded() throws SQLException {
        DatabaseMetaData metaData = con.getMetaData();
        if (SqLiteMigrater.isMigrationRequired(metaData, tableName, col)) {
            // The migration reloads this data source, which reconnects to the recreated table.
            // Connecting again here would leak the connection opened by that reload.
            new SqLiteMigrater(settings, dataFolder).performMigration(this);
        }
    }

    /** Returns the current connection; the migrater must re-read it after a reload. */
    Connection currentConnection() {
        return con;
    }

    @Override
    protected boolean isColumnMissing(DatabaseMetaData metaData, String columnName) throws SQLException {
        return SqlDataSourceUtils.isColumnMissing(metaData, null, tableName, columnName);
    }

    @Override
    public synchronized void reload() {
        // Reads no longer use this monitor, so take both read locks to make sure no query runs on a
        // connection that is being closed and reopened.
        synchronized (readLock) {
            synchronized (scanLock) {
                closeConnection();
                try {
                    this.connect();
                    this.setup();
                    this.migrateIfNeeded();
                } catch (SQLException ex) {
                    logger.logException("Error while reloading SQLite:", ex);
                }
            }
        }
    }

    @Override
    public PlayerAuth getAuth(String user) {
        return readOnPointConnection(connection -> {
            try (PreparedStatement pst = connection.prepareStatement(getFindAuthSql())) {
                pst.setString(1, user);
                try (ResultSet rs = pst.executeQuery()) {
                    if (rs.next()) {
                        SqlDataSourceUtils.ColumnIndexes indexes =
                            SqlDataSourceUtils.resolveColumnIndexes(rs, col);
                        return SqlDataSourceUtils.buildAuthFromResultSet(rs, col, indexes, false);
                    }
                }
            }
            return null;
        }, null);
    }

    @Override
    public synchronized Set<String> getRecordsToPurge(long until) {
        try {
            return findRecordsToPurge(con, getFindRecordsToPurgeSql(), until);
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return new HashSet<>();
    }

    @Override
    public synchronized void purgeRecords(Collection<String> toPurge) {
        try {
            deleteRecords(con, deleteByNameSql, toPurge);
        } catch (SQLException ex) {
            logSqlException(ex);
        }
    }

    @Override
    public synchronized boolean removeAuth(String user) {
        try (PreparedStatement pst = con.prepareStatement(deleteByNameSql)) {
            pst.setString(1, user.toLowerCase(Locale.ROOT));
            pst.executeUpdate();
            return true;
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return false;
    }

    @Override
    public synchronized void closeConnection() {
        dedicatedConnections = false;
        closeAuxiliaryConnection(scanCon, con);
        closeAuxiliaryConnection(readCon, con);
        scanCon = con;
        readCon = con;
        readColumnsHandler = columnsHandler;
        try {
            if (con != null && !con.isClosed()) {
                con.close();
            }
        } catch (SQLException ex) {
            logSqlException(ex);
        }
    }

    private static void closeAuxiliaryConnection(Connection auxiliary, Connection main) {
        if (auxiliary != null && auxiliary != main) {
            try {
                if (!auxiliary.isClosed()) {
                    auxiliary.close();
                }
            } catch (SQLException ex) {
                logSqlException(ex);
            }
        }
    }

    @Override
    public DataSourceType getType() {
        return DataSourceType.SQLITE;
    }

    @Override
    protected AuthMeColumnsHandler getReadColumnsHandler() {
        return readColumnsHandler;
    }

    /** Runs a read-only JDBC action on the point-lookup connection without holding the write monitor. */
    private <T> T readOnPointConnection(SqlRead<T> action, T fallback) {
        if (!dedicatedConnections) {
            synchronized (this) {
                return executeRead(action, con, fallback);
            }
        }
        synchronized (readLock) {
            return executeRead(action, readCon, fallback);
        }
    }

    /** Runs a bulk read on its own connection, so a slow scan cannot delay point lookups or writes. */
    private <T> T readOnScanConnection(SqlRead<T> action, T fallback) {
        if (!dedicatedConnections) {
            synchronized (this) {
                return executeRead(action, con, fallback);
            }
        }
        synchronized (scanLock) {
            return executeRead(action, scanCon, fallback);
        }
    }

    /** Runs the given read action, which uses the read handler bound to the point-lookup connection. */
    private <T> T pointRead(Supplier<T> action) {
        if (!dedicatedConnections) {
            synchronized (this) {
                return action.get();
            }
        }
        synchronized (readLock) {
            return action.get();
        }
    }

    private static <T> T executeRead(SqlRead<T> action, Connection connection, T fallback) {
        try {
            return action.read(connection);
        } catch (SQLException ex) {
            logSqlException(ex);
            return fallback;
        }
    }

    @FunctionalInterface
    private interface SqlRead<T> {
        T read(Connection connection) throws SQLException;
    }

    private List<PlayerAuth> getAuths(String sql) {
        return readOnScanConnection(connection -> {
            // The recent-logins query returns at most ten rows; avoid resizing for that common case.
            List<PlayerAuth> auths = new ArrayList<>(10);
            try (PreparedStatement pst = connection.prepareStatement(sql);
                 ResultSet rs = pst.executeQuery()) {
                SqlDataSourceUtils.ColumnIndexes indexes = SqlDataSourceUtils.resolveColumnIndexes(rs, col);
                while (rs.next()) {
                    auths.add(SqlDataSourceUtils.buildAuthFromResultSet(rs, col, indexes, false));
                }
            }
            return auths;
        }, new ArrayList<>());
    }

    @Override
    public List<PlayerAuth> getAllAuths() {
        return getAuths(findAllSql);
    }

    @Override
    public List<String> getLoggedPlayersWithEmptyMail() {
        return readOnScanConnection(
            connection -> findLoggedWithEmptyMail(connection, findLoggedWithEmptyEmailSql), new ArrayList<>());
    }

    @Override
    public List<PlayerAuth> getRecentlyLoggedInPlayers() {
        return getAuths(findRecentLoginsSql);
    }

    @Override
    public synchronized boolean setTotpKey(String user, String totpKey) {
        try {
            return updateTotpKey(con, updateTotpSql, user, totpKey);
        } catch (SQLException e) {
            logSqlException(e);
        }
        return false;
    }

    @Override
    String getJdbcUrl(String dataPath, String ignored, String database) {
        return "jdbc:sqlite:" + dataPath + File.separator + database + ".db";
    }

    // ---------------------------------------------------------------------------
    // Wrappers for AbstractSqlDataSource methods.
    // Writes stay on the main connection under this instance's monitor. Reads use the dedicated
    // read-only connections when available, serialized only per read connection.
    // ---------------------------------------------------------------------------

    @Override
    public boolean isAuthAvailable(String user) {
        return pointRead(() -> super.isAuthAvailable(user));
    }

    @Override
    public HashedPassword getPassword(String user) {
        return pointRead(() -> super.getPassword(user));
    }

    @Override
    public synchronized boolean saveAuth(PlayerAuth auth) {
        return super.saveAuth(auth);
    }

    @Override
    public synchronized boolean saveAuthBatch(Collection<PlayerAuth> auths) {
        if (auths.isEmpty()) {
            return true;
        }
        try {
            con.setAutoCommit(false);
            try {
                insertAuths(auths);
                con.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                // Roll back the whole batch instead of undoing rows one by one via removeAuth.
                try {
                    con.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                if (e instanceof SQLException) {
                    logSqlException((SQLException) e);
                } else {
                    logger.logException("Could not save converter batch, rolled back:", e);
                }
                return false;
            } finally {
                con.setAutoCommit(true);
            }
        } catch (SQLException e) {
            logSqlException(e);
            return false;
        }
    }

    /**
     * Inserts all given accounts on the single write connection. SQLite has no {@code DEFAULT}
     * keyword in INSERT values, so a missing email is bound as null. The caller owns the transaction.
     */
    private void insertAuths(Collection<PlayerAuth> auths) throws SQLException {
        Map<Boolean, PreparedStatement> statements = new HashMap<>(2);
        try {
            for (PlayerAuth auth : auths) {
                boolean withLocation = auth.getWorld() != null;
                PreparedStatement pst = statements.get(withLocation);
                if (pst == null) {
                    pst = con.prepareStatement(buildBatchInsertSql(withLocation));
                    statements.put(withLocation, pst);
                }
                bindBatchInsert(pst, auth, withLocation);
                pst.addBatch();
            }
            for (PreparedStatement pst : statements.values()) {
                pst.executeBatch();
            }
        } finally {
            for (PreparedStatement pst : statements.values()) {
                pst.close();
            }
        }
    }

    /** Builds the batch INSERT from the configured table and column names of the AuthMe table. */
    private String buildBatchInsertSql(boolean withLocation) {
        List<String> columns = new ArrayList<>(20);
        addInsertColumn(columns, col.NAME);
        addInsertColumn(columns, col.REAL_NAME);
        addInsertColumn(columns, col.PASSWORD);
        if (!col.SALT.isEmpty()) {
            addInsertColumn(columns, col.SALT);
        }
        addInsertColumn(columns, col.EMAIL);
        addInsertColumn(columns, col.REGISTRATION_DATE);
        addInsertColumn(columns, col.REGISTRATION_IP);
        if (!col.PLAYER_UUID.isEmpty()) {
            addInsertColumn(columns, col.PLAYER_UUID);
        }
        addInsertColumn(columns, col.LAST_IP);
        addInsertColumn(columns, col.LAST_LOGIN);
        if (withLocation) {
            addInsertColumn(columns, col.LASTLOC_X);
            addInsertColumn(columns, col.LASTLOC_Y);
            addInsertColumn(columns, col.LASTLOC_Z);
            addInsertColumn(columns, col.LASTLOC_WORLD);
            addInsertColumn(columns, col.LASTLOC_YAW);
            addInsertColumn(columns, col.LASTLOC_PITCH);
        }
        if (!col.PREMIUM_UUID.isEmpty()) {
            addInsertColumn(columns, col.PREMIUM_UUID);
        }
        return "INSERT INTO " + tableName + " (" + String.join(", ", columns) + ") VALUES ("
            + String.join(", ", Collections.nCopies(columns.size(), "?")) + ");";
    }

    private static void addInsertColumn(List<String> columns, String column) {
        columns.add(column);
    }

    /** Binds one auth to the statement built by {@link #buildBatchInsertSql}. */
    private void bindBatchInsert(PreparedStatement pst, PlayerAuth auth, boolean withLocation)
            throws SQLException {
        int index = 1;
        pst.setString(index++, auth.getNickname());
        pst.setString(index++, auth.getRealName());
        HashedPassword password = auth.getPassword();
        pst.setString(index++, password.getHash());
        if (!col.SALT.isEmpty()) {
            pst.setString(index++, password.getSalt());
        }
        pst.setString(index++, auth.getEmail());
        pst.setLong(index++, auth.getRegistrationDate());
        pst.setString(index++, auth.getRegistrationIp());
        if (!col.PLAYER_UUID.isEmpty()) {
            pst.setString(index++, auth.getUuid() == null ? null : auth.getUuid().toString());
        }
        pst.setString(index++, auth.getLastIp());
        Long lastLogin = auth.getLastLogin();
        if (lastLogin == null) {
            pst.setNull(index++, Types.BIGINT);
        } else {
            pst.setLong(index++, lastLogin);
        }
        if (withLocation) {
            pst.setDouble(index++, auth.getQuitLocX());
            pst.setDouble(index++, auth.getQuitLocY());
            pst.setDouble(index++, auth.getQuitLocZ());
            pst.setString(index++, auth.getWorld());
            pst.setFloat(index++, auth.getYaw());
            pst.setFloat(index++, auth.getPitch());
        }
        if (!col.PREMIUM_UUID.isEmpty()) {
            pst.setString(index, auth.getPremiumUuid() == null ? null : auth.getPremiumUuid().toString());
        }
    }

    @Override
    public boolean hasSession(String user) {
        return pointRead(() -> super.hasSession(user));
    }

    @Override
    public synchronized boolean updateSession(PlayerAuth auth) {
        return super.updateSession(auth);
    }

    @Override
    public synchronized boolean updatePassword(PlayerAuth auth) {
        return super.updatePassword(auth);
    }

    @Override
    public synchronized boolean updatePassword(String user, HashedPassword password) {
        return super.updatePassword(user, password);
    }

    @Override
    public synchronized boolean updateOnQuit(PlayerAuth auth) {
        return super.updateOnQuit(auth);
    }

    @Override
    public synchronized boolean updateQuitLoc(PlayerAuth auth) {
        return super.updateQuitLoc(auth);
    }

    @Override
    public List<String> getAllAuthsByIp(String ip) {
        return pointRead(() -> super.getAllAuthsByIp(ip));
    }

    @Override
    public int countAuthsByEmail(String email) {
        return pointRead(() -> super.countAuthsByEmail(email));
    }

    @Override
    public synchronized boolean updateEmail(PlayerAuth auth) {
        return super.updateEmail(auth);
    }

    @Override
    public boolean isLogged(String user) {
        return pointRead(() -> super.isLogged(user));
    }

    @Override
    public synchronized void setLogged(String user) {
        super.setLogged(user);
    }

    @Override
    public synchronized void setUnlogged(String user) {
        super.setUnlogged(user);
    }

    @Override
    public synchronized void grantSession(String user) {
        super.grantSession(user);
    }

    @Override
    public synchronized void revokeSession(String user) {
        super.revokeSession(user);
    }

    @Override
    public synchronized void purgeLogged() {
        super.purgeLogged();
    }

    @Override
    public int getAccountsRegistered() {
        return pointRead(() -> super.getAccountsRegistered());
    }

    @Override
    public synchronized boolean updatePremiumUuid(PlayerAuth auth) {
        return super.updatePremiumUuid(auth);
    }

    @Override
    public List<String> getPremiumUsernames() {
        return pointRead(() -> super.getPremiumUsernames());
    }

    @Override
    public synchronized boolean updateRealName(String user, String realName) {
        return super.updateRealName(user, realName);
    }

    @Override
    public DataSourceValue<String> getEmail(String user) {
        return pointRead(() -> super.getEmail(user));
    }
}
