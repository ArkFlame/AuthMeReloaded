package fr.xephi.authme.datasource;

import com.zaxxer.hikari.pool.HikariPool.PoolInitializationException;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.columnshandler.AuthMeColumnsHandler;
import fr.xephi.authme.datasource.mysqlextensions.MySqlExtensionsFactory;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import fr.xephi.authme.settings.properties.HooksSettings;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static fr.xephi.authme.datasource.SqlDataSourceUtils.logSqlException;

/**
 * Common implementation of the data source operations for SQL databases that obtain their
 * connections from a Hikari pool (MySQL, MariaDB and PostgreSQL). Subclasses take care of the
 * pool configuration and of creating/updating the database-specific table schema.
 */
public abstract class AbstractHikariSqlDataSource extends AbstractSqlDataSource implements SqlConnectionSource {

    private static final ConsoleLogger LOGGER = ConsoleLoggerFactory.get(AbstractHikariSqlDataSource.class);

    private String updateOtherUsernamesSql;

    private String host;
    private String port;
    private String username;
    private String password;
    private String database;
    private int poolSize;
    private int maxLifetime;

    /**
     * Loads the connection settings shared by every Hikari-based SQL data source.
     */
    protected void setCommonParameters(Settings settings, MySqlExtensionsFactory extensionsFactory) {
        this.host = settings.getProperty(DatabaseSettings.MYSQL_HOST);
        this.port = settings.getProperty(DatabaseSettings.MYSQL_PORT);
        this.username = settings.getProperty(DatabaseSettings.MYSQL_USERNAME);
        this.password = settings.getProperty(DatabaseSettings.MYSQL_PASSWORD);
        this.database = settings.getProperty(DatabaseSettings.MYSQL_DATABASE);
        this.tableName = settings.getProperty(DatabaseSettings.MYSQL_TABLE);
        this.columnOthers = settings.getProperty(HooksSettings.MYSQL_OTHER_USERNAME_COLS);
        this.col = new Columns(settings);
        this.columnsHandler = AuthMeColumnsHandler.createForMySql(this::getConnection, settings);
        this.sqlExtension = extensionsFactory.buildExtension(col);
        this.poolSize = settings.getProperty(DatabaseSettings.MYSQL_POOL_SIZE);
        this.maxLifetime = settings.getProperty(DatabaseSettings.MYSQL_CONNECTION_MAX_LIFETIME);
        initSqlStrings(col.NAME + "=?");
    }

    protected String getHost() {
        return host;
    }

    protected String getPort() {
        return port;
    }

    protected String getUsername() {
        return username;
    }

    protected String getPassword() {
        return password;
    }

    protected String getDatabase() {
        return database;
    }

    protected int getPoolSize() {
        return poolSize;
    }

    protected int getMaxLifetime() {
        return maxLifetime;
    }

    @Override
    protected void initSqlStrings(String authNameCondition) {
        super.initSqlStrings(authNameCondition);
        updateOtherUsernamesSql = columnOthers.isEmpty() ? null
            : "UPDATE " + tableName + " SET " + String.join("=?, ", columnOthers) + "=? WHERE "
            + col.NAME + "=?;";
    }

    @Override
    public Connection getConnection() throws SQLException {
        return ds.getConnection();
    }

    @Override
    public void closeConnection() {
        if (ds != null && !ds.isClosed()) {
            ds.close();
        }
    }

    /** Sets up the Hikari pool, logging configuration failures before rethrowing. */
    protected void setupPool(Runnable poolSetup, ConsoleLogger logger) {
        try {
            poolSetup.run();
        } catch (RuntimeException e) {
            if (e instanceof IllegalArgumentException) {
                logger.warning("Invalid database arguments! Please check your configuration!");
            } else if (e instanceof PoolInitializationException) {
                logger.warning("Can't initialize database connection! Please check your configuration!");
            }
            logger.warning("If this error persists, please report it to the developer!");
            logger.warning("Can't use the Hikari Connection Pool! Please, report this error to the developer!");
            throw e;
        }
    }

    /** Closes and re-creates the Hikari pool with the given setup. */
    protected void reloadPool(Runnable poolSetup, ConsoleLogger logger) {
        if (ds != null) {
            ds.close();
        }
        poolSetup.run();
        logger.info("Hikari ConnectionPool arguments reloaded!");
    }

    @Override
    public PlayerAuth getAuth(String user) {
        try (Connection con = getConnection(); PreparedStatement pst = con.prepareStatement(getFindAuthSql())) {
            pst.setString(1, user.toLowerCase(Locale.ROOT));
            try (ResultSet rs = pst.executeQuery()) {
                if (rs.next()) {
                    int id = rs.getInt(col.ID);
                    SqlDataSourceUtils.ColumnIndexes indexes = SqlDataSourceUtils.resolveColumnIndexes(rs, col);
                    PlayerAuth auth = SqlDataSourceUtils.buildAuthFromResultSet(rs, col, indexes, true);
                    // A failed extension lookup leaves a stale password from the main table; using it could
                    // accept the wrong credentials, so reject the lookup instead of returning partial data.
                    try {
                        sqlExtension.extendAuth(auth, id, con);
                    } catch (SQLException e) {
                        LOGGER.logException("Could not load forum extension data for '" + user
                            + "', rejecting the lookup to avoid using stale credentials:", e);
                        return null;
                    }
                    return auth;
                }
            }
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return null;
    }

    @Override
    public boolean saveAuth(PlayerAuth auth) {
        // If the primary INSERT failed, there is no account to extend; reporting success would hide it.
        if (!super.saveAuth(auth)) {
            return false;
        }

        try (Connection con = getConnection()) {
            // One commit for the integration writes instead of one per statement, and no half-updated
            // forum identity if the second write fails.
            SqlDataSourceUtils.runInTransaction(con, () -> {
                if (updateOtherUsernamesSql != null) {
                    try (PreparedStatement pst = con.prepareStatement(updateOtherUsernamesSql)) {
                        int index = 1;
                        for (String ignored : columnOthers) {
                            pst.setString(index++, auth.getRealName());
                        }
                        pst.setString(index, auth.getNickname());
                        pst.executeUpdate();
                    }
                }
                sqlExtension.saveAuth(auth, con);
            });
            return true;
        } catch (SQLException ex) {
            logSqlException(ex);
            // Do not keep the half-created account that this call reports as failed
            removeAuth(auth.getNickname());
        }
        return false;
    }

    @Override
    public boolean saveAuthBatch(Collection<PlayerAuth> auths) {
        if (auths.isEmpty()) {
            return true;
        }
        try (Connection con = getConnection()) {
            con.setAutoCommit(false);
            try {
                insertAuths(con, auths);
                con.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                // A rollback must not go through removeAuth(): unlike the single-row saveAuth path,
                // nothing is committed yet and the transaction undoes every inserted row at once.
                try {
                    con.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                if (e instanceof SQLException) {
                    logSqlException((SQLException) e);
                } else {
                    LOGGER.logException("Could not save converter batch, rolled back:", e);
                }
                return false;
            } finally {
                // Do not hand a connection with auto-commit disabled back to the pool.
                try {
                    con.setAutoCommit(true);
                } catch (SQLException ignored) {
                    // The connection is about to be returned to the pool; closing discards it if broken.
                }
            }
        } catch (SQLException | RuntimeException e) {
            if (e instanceof SQLException) {
                logSqlException((SQLException) e);
            } else {
                LOGGER.logException("Could not obtain a connection for the converter batch:", e);
            }
            return false;
        }
    }

    /**
     * Inserts all given accounts and their extension data on one connection. The caller owns the
     * transaction. Rows are grouped into at most four prepared statements by whether they carry a
     * quit location and whether their email must use the SQL {@code DEFAULT} keyword; a homogeneous
     * batch therefore uses a single prepared INSERT.
     */
    private void insertAuths(Connection con, Collection<PlayerAuth> auths) throws SQLException {
        Map<Integer, PreparedStatement> statements = new HashMap<>();
        try {
            for (PlayerAuth auth : auths) {
                boolean withLocation = auth.getWorld() != null;
                boolean emailDefault = auth.getEmail() == null;
                int variant = (withLocation ? 1 : 0) | (emailDefault ? 2 : 0);
                PreparedStatement pst = statements.get(variant);
                if (pst == null) {
                    pst = con.prepareStatement(buildBatchInsertSql(withLocation, emailDefault));
                    statements.put(variant, pst);
                }
                bindBatchInsert(pst, auth, withLocation, emailDefault);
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
        for (PlayerAuth auth : auths) {
            if (updateOtherUsernamesSql != null) {
                try (PreparedStatement pst = con.prepareStatement(updateOtherUsernamesSql)) {
                    int index = 1;
                    for (String ignored : columnOthers) {
                        pst.setString(index++, auth.getRealName());
                    }
                    pst.setString(index, auth.getNickname());
                    pst.executeUpdate();
                }
            }
            sqlExtension.saveAuth(auth, con);
        }
    }

    /** Builds the batch INSERT from the configured table and column names of the AuthMe table. */
    private String buildBatchInsertSql(boolean withLocation, boolean emailDefault) {
        StringBuilder names = new StringBuilder("INSERT INTO ").append(tableName).append(" (");
        StringBuilder values = new StringBuilder(") VALUES (");
        List<String> columns = new ArrayList<>(20);
        List<String> placeholders = new ArrayList<>(20);
        addInsertColumn(columns, placeholders, col.NAME, false);
        addInsertColumn(columns, placeholders, col.REAL_NAME, false);
        addInsertColumn(columns, placeholders, col.PASSWORD, false);
        if (!col.SALT.isEmpty()) {
            addInsertColumn(columns, placeholders, col.SALT, false);
        }
        addInsertColumn(columns, placeholders, col.EMAIL, emailDefault);
        addInsertColumn(columns, placeholders, col.REGISTRATION_DATE, false);
        addInsertColumn(columns, placeholders, col.REGISTRATION_IP, false);
        if (!col.PLAYER_UUID.isEmpty()) {
            addInsertColumn(columns, placeholders, col.PLAYER_UUID, false);
        }
        addInsertColumn(columns, placeholders, col.LAST_IP, false);
        addInsertColumn(columns, placeholders, col.LAST_LOGIN, false);
        if (withLocation) {
            addInsertColumn(columns, placeholders, col.LASTLOC_X, false);
            addInsertColumn(columns, placeholders, col.LASTLOC_Y, false);
            addInsertColumn(columns, placeholders, col.LASTLOC_Z, false);
            addInsertColumn(columns, placeholders, col.LASTLOC_WORLD, false);
            addInsertColumn(columns, placeholders, col.LASTLOC_YAW, false);
            addInsertColumn(columns, placeholders, col.LASTLOC_PITCH, false);
        }
        if (!col.PREMIUM_UUID.isEmpty()) {
            addInsertColumn(columns, placeholders, col.PREMIUM_UUID, false);
        }
        names.append(String.join(", ", columns)).append(values)
            .append(String.join(", ", placeholders)).append(");");
        return names.toString();
    }

    private static void addInsertColumn(List<String> columns, List<String> placeholders,
                                        String column, boolean useDefault) {
        columns.add(column);
        placeholders.add(useDefault ? "DEFAULT" : "?");
    }

    /** Binds one auth to the statement built by {@link #buildBatchInsertSql}; returns the next index. */
    private int bindBatchInsert(PreparedStatement pst, PlayerAuth auth, boolean withLocation,
                                boolean emailDefault) throws SQLException {
        int index = 1;
        pst.setString(index++, auth.getNickname());
        pst.setString(index++, auth.getRealName());
        HashedPassword password = auth.getPassword();
        pst.setString(index++, password.getHash());
        if (!col.SALT.isEmpty()) {
            pst.setString(index++, password.getSalt());
        }
        if (!emailDefault) {
            pst.setString(index++, auth.getEmail());
        }
        pst.setLong(index++, auth.getRegistrationDate());
        pst.setString(index++, auth.getRegistrationIp());
        if (!col.PLAYER_UUID.isEmpty()) {
            pst.setString(index++, Objects.toString(auth.getUuid(), null));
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
            pst.setString(index++, Objects.toString(auth.getPremiumUuid(), null));
        }
        return index;
    }

    @Override
    public Set<String> getRecordsToPurge(long until) {
        try (Connection con = getConnection()) {
            return findRecordsToPurge(con, getFindRecordsToPurgeSql(), until);
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return new HashSet<>();
    }

    @Override
    public boolean updatePassword(String user, HashedPassword password) {
        if (!super.updatePassword(user, password)) {
            return false;
        }
        // The AuthMe row is already updated; an integration table failure must not hide that from the cache
        try (Connection con = getConnection()) {
            sqlExtension.changePassword(user.toLowerCase(Locale.ROOT), password, con);
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return true;
    }

    @Override
    public boolean removeAuth(String user) {
        String name = user.toLowerCase(Locale.ROOT);
        try (Connection con = getConnection()) {
            // One transaction so a failure cannot leave extension rows deleted but the account in place
            con.setAutoCommit(false);
            try (PreparedStatement pst = con.prepareStatement(deleteByNameSql)) {
                sqlExtension.removeAuth(name, con);
                pst.setString(1, name);
                pst.executeUpdate();
                con.commit();
                return true;
            } catch (SQLException ex) {
                con.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return false;
    }

    @Override
    public List<PlayerAuth> getAllAuths() {
        List<PlayerAuth> auths = new ArrayList<>();
        Map<Integer, PlayerAuth> authsById = new LinkedHashMap<>();
        try (Connection con = getConnection(); PreparedStatement pst = con.prepareStatement(findAllSql);
             ResultSet rs = pst.executeQuery()) {
            SqlDataSourceUtils.ColumnIndexes indexes = SqlDataSourceUtils.resolveColumnIndexes(rs, col);
            while (rs.next()) {
                PlayerAuth auth = SqlDataSourceUtils.buildAuthFromResultSet(rs, col, indexes, true);
                auths.add(auth);
                authsById.put(rs.getInt(col.ID), auth);
            }
            // One batched lookup for the forum table instead of one query per account.
            try {
                sqlExtension.extendAuths(authsById, con);
            } catch (SQLException e) {
                String names = authsById.values().stream().map(PlayerAuth::getNickname)
                    .collect(Collectors.joining(", "));
                LOGGER.logException("Could not load forum extension data for '" + names
                    + "', skipping all accounts to avoid using stale credentials:", e);
                return Collections.emptyList();
            }
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return auths;
    }

    @Override
    public List<String> getLoggedPlayersWithEmptyMail() {
        try (Connection con = getConnection()) {
            return findLoggedWithEmptyMail(con, findLoggedWithEmptyEmailSql);
        } catch (SQLException ex) {
            logSqlException(ex);
        }
        return new ArrayList<>();
    }

    @Override
    public List<PlayerAuth> getRecentlyLoggedInPlayers() {
        List<PlayerAuth> players = new ArrayList<>(10);
        try (Connection con = getConnection();
             PreparedStatement pst = con.prepareStatement(findRecentLoginsSql);
             ResultSet rs = pst.executeQuery()) {
            SqlDataSourceUtils.ColumnIndexes indexes = SqlDataSourceUtils.resolveColumnIndexes(rs, col);
            while (rs.next()) {
                players.add(SqlDataSourceUtils.buildAuthFromResultSet(rs, col, indexes, true));
            }
        } catch (SQLException e) {
            logSqlException(e);
        }
        return players;
    }

    @Override
    public void purgeRecords(Collection<String> toPurge) {
        try (Connection con = getConnection()) {
            deleteRecords(con, deleteByNameSql, toPurge);
        } catch (SQLException ex) {
            logSqlException(ex);
        }
    }

    @Override
    public boolean setTotpKey(String user, String totpKey) {
        try (Connection con = getConnection()) {
            return updateTotpKey(con, updateTotpSql, user, totpKey);
        } catch (SQLException e) {
            logSqlException(e);
        }
        return false;
    }
}
