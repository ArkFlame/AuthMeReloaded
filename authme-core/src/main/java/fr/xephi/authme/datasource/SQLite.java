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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static fr.xephi.authme.datasource.SqlDataSourceUtils.logSqlException;

/**
 * SQLite data source.
 */
@SuppressWarnings({"checkstyle:AbbreviationAsWordInName"}) // Justification: Class name cannot be changed anymore
public class SQLite extends AbstractSqlDataSource {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(SQLite.class);
    private final Settings settings;
    private final File dataFolder;
    private final String database;
    private Connection con;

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
        this.con = DriverManager.getConnection(this.getJdbcUrl(this.dataFolder.getAbsolutePath(), "", this.database));
        this.columnsHandler = AuthMeColumnsHandler.createForSqlite(con, settings);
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
        closeConnection();
        try {
            this.connect();
            this.setup();
            this.migrateIfNeeded();
        } catch (SQLException ex) {
            logger.logException("Error while reloading SQLite:", ex);
        }
    }

    @Override
    public synchronized PlayerAuth getAuth(String user) {
        try (PreparedStatement pst = con.prepareStatement(getFindAuthSql())) {
            pst.setString(1, user);
            try (ResultSet rs = pst.executeQuery()) {
                if (rs.next()) {
                    SqlDataSourceUtils.ColumnIndexes indexes = SqlDataSourceUtils.resolveColumnIndexes(rs, col);
                    return SqlDataSourceUtils.buildAuthFromResultSet(rs, col, indexes, false);
                }
            }
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return null;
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
        try {
            if (con != null && !con.isClosed()) {
                con.close();
            }
        } catch (SQLException ex) {
            logSqlException(ex);
        }
    }

    @Override
    public DataSourceType getType() {
        return DataSourceType.SQLITE;
    }

    private List<PlayerAuth> getAuths(String sql) {
        // The recent-logins query returns at most ten rows; avoid resizing for that common case.
        List<PlayerAuth> auths = new ArrayList<>(10);
        try (PreparedStatement pst = con.prepareStatement(sql); ResultSet rs = pst.executeQuery()) {
            SqlDataSourceUtils.ColumnIndexes indexes = SqlDataSourceUtils.resolveColumnIndexes(rs, col);
            while (rs.next()) {
                auths.add(SqlDataSourceUtils.buildAuthFromResultSet(rs, col, indexes, false));
            }
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return auths;
    }

    @Override
    public synchronized List<PlayerAuth> getAllAuths() {
        return getAuths(findAllSql);
    }

    @Override
    public synchronized List<String> getLoggedPlayersWithEmptyMail() {
        try {
            return findLoggedWithEmptyMail(con, findLoggedWithEmptyEmailSql);
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return new ArrayList<>();
    }

    @Override
    public synchronized List<PlayerAuth> getRecentlyLoggedInPlayers() {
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
    // Synchronized wrappers for AbstractSqlDataSource methods
    // All operations share a single Connection, so we must serialize access.
    // ---------------------------------------------------------------------------

    @Override
    public synchronized boolean isAuthAvailable(String user) {
        return super.isAuthAvailable(user);
    }

    @Override
    public synchronized HashedPassword getPassword(String user) {
        return super.getPassword(user);
    }

    @Override
    public synchronized boolean saveAuth(PlayerAuth auth) {
        return super.saveAuth(auth);
    }

    @Override
    public synchronized boolean hasSession(String user) {
        return super.hasSession(user);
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
    public synchronized List<String> getAllAuthsByIp(String ip) {
        return super.getAllAuthsByIp(ip);
    }

    @Override
    public synchronized int countAuthsByEmail(String email) {
        return super.countAuthsByEmail(email);
    }

    @Override
    public synchronized boolean updateEmail(PlayerAuth auth) {
        return super.updateEmail(auth);
    }

    @Override
    public synchronized boolean isLogged(String user) {
        return super.isLogged(user);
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
    public synchronized int getAccountsRegistered() {
        return super.getAccountsRegistered();
    }

    @Override
    public synchronized boolean updatePremiumUuid(PlayerAuth auth) {
        return super.updatePremiumUuid(auth);
    }

    @Override
    public synchronized List<String> getPremiumUsernames() {
        return super.getPremiumUsernames();
    }

    @Override
    public synchronized boolean updateRealName(String user, String realName) {
        return super.updateRealName(user, realName);
    }

    @Override
    public synchronized DataSourceValue<String> getEmail(String user) {
        return super.getEmail(user);
    }
}
