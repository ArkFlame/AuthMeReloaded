package fr.xephi.authme.datasource;

import com.zaxxer.hikari.HikariDataSource;
import ch.jalu.datasourcecolumns.data.DataSourceValue;
import ch.jalu.datasourcecolumns.data.DataSourceValueImpl;
import ch.jalu.datasourcecolumns.data.DataSourceValues;
import ch.jalu.datasourcecolumns.data.UpdateValues;
import ch.jalu.datasourcecolumns.predicate.AlwaysTruePredicate;
import ch.jalu.datasourcecolumns.predicate.Predicate;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.columnshandler.AuthMeColumns;
import fr.xephi.authme.datasource.columnshandler.ColumnContext;
import fr.xephi.authme.datasource.columnshandler.DataSourceColumn;
import fr.xephi.authme.datasource.mysqlextensions.MySqlExtension;
import fr.xephi.authme.datasource.columnshandler.AuthMeColumnsHandler;
import fr.xephi.authme.security.crypts.HashedPassword;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static ch.jalu.datasourcecolumns.data.UpdateValues.with;
import static ch.jalu.datasourcecolumns.predicate.StandardPredicates.eq;
import static ch.jalu.datasourcecolumns.predicate.StandardPredicates.eqIgnoreCase;
import static ch.jalu.datasourcecolumns.predicate.StandardPredicates.isNotNull;
import static fr.xephi.authme.datasource.SqlDataSourceUtils.logSqlException;

/** Common type for SQL-based data sources. Subclasses must initialize {@link #columnsHandler} on creation. */
public abstract class AbstractSqlDataSource implements DataSource {

    protected AuthMeColumnsHandler columnsHandler;
    protected HikariDataSource ds;
    protected String tableName;
    protected Columns col;
    protected List<String> columnOthers;
    protected MySqlExtension sqlExtension;
    // Built once after the table and column names are known, then reused for every call.
    protected String findAllSql;
    protected String deleteByNameSql;
    protected String findLoggedWithEmptyEmailSql;
    protected String findRecentLoginsSql;
    protected String updateTotpSql;
    protected String enableTotpSql;
    private String findAuthSql;
    private String findRecordsToPurgeSql;

    /** Initializes the shared SQL strings; requires the table/column names and dialect settings to be set. */
    protected void initSqlStrings(String authNameCondition) {
        findAllSql = "SELECT * FROM " + tableName + ";";
        deleteByNameSql = "DELETE FROM " + tableName + " WHERE " + col.NAME + "=?;";
        // Blank emails written by external plugins count as empty, matching Utils#isEmptyEmail().
        findLoggedWithEmptyEmailSql = "SELECT " + col.REAL_NAME + " FROM " + tableName + " WHERE "
            + col.IS_LOGGED + " = 1 AND (" + col.EMAIL + " = '" + PlayerAuth.DB_EMAIL_DEFAULT
            + "' OR " + col.EMAIL + " IS NULL OR " + col.EMAIL + " = '');";
        findRecentLoginsSql = "SELECT * FROM " + tableName + " ORDER BY " + col.LAST_LOGIN + " DESC LIMIT 10;";
        updateTotpSql = "UPDATE " + tableName + " SET " + col.TOTP_KEY + " = ? WHERE " + col.NAME + " = ?";
        enableTotpSql = updateTotpSql + " AND " + col.TOTP_KEY + " IS NULL";
        findAuthSql = "SELECT * FROM " + tableName + " WHERE " + authNameCondition + ";";
        // Equivalent to GREATEST/MAX(COALESCE(lastlogin, 0), COALESCE(regdate, 0)) < ? but leaves both
        // columns bare so an index on either column can be used by the query planner.
        findRecordsToPurgeSql = "SELECT " + col.NAME + " FROM " + tableName + " WHERE ("
            + col.LAST_LOGIN + " IS NULL OR " + col.LAST_LOGIN + " < ?) AND ("
            + col.REGISTRATION_DATE + " IS NULL OR " + col.REGISTRATION_DATE + " < ?);";
    }

    /**
     * Returns the handler used by read-only lookups. MySQL and PostgreSQL share the write handler because their
     * connections come from a pool; SQLite overrides this to use a dedicated read-only connection.
     */
    protected AuthMeColumnsHandler getReadColumnsHandler() {
        return columnsHandler;
    }

    protected String getFindAuthSql() {
        return findAuthSql;
    }

    protected String getFindRecordsToPurgeSql() {
        return findRecordsToPurgeSql;
    }

    @Override
    public boolean isAuthAvailable(String user) {
        try {
            return getReadColumnsHandler().retrieve(user, AuthMeColumns.NAME).rowExists();
        } catch (SQLException e) {
            logSqlException(e);
            return false;
        }
    }

    @Override
    public HashedPassword getPassword(String user) {
        try {
            DataSourceValues values =
                getReadColumnsHandler().retrieve(user, AuthMeColumns.PASSWORD, AuthMeColumns.SALT);
            return values.rowExists()
                ? new HashedPassword(values.get(AuthMeColumns.PASSWORD), values.get(AuthMeColumns.SALT))
                : null;
        } catch (SQLException e) {
            logSqlException(e);
            return null;
        }
    }

    @Override
    public boolean saveAuth(PlayerAuth auth) {
        return columnsHandler.insert(auth,
            AuthMeColumns.NAME, AuthMeColumns.NICK_NAME, AuthMeColumns.PASSWORD, AuthMeColumns.SALT,
            AuthMeColumns.EMAIL, AuthMeColumns.REGISTRATION_DATE, AuthMeColumns.REGISTRATION_IP,
            AuthMeColumns.UUID);
    }

    @Override
    public boolean hasSession(String user) {
        return isFlagSet(user, AuthMeColumns.HAS_SESSION);
    }

    @Override
    public boolean updateSession(PlayerAuth auth) {
        return columnsHandler.update(auth, AuthMeColumns.LAST_IP, AuthMeColumns.LAST_LOGIN, AuthMeColumns.NICK_NAME);
    }

    @Override
    public boolean updateOnQuit(PlayerAuth auth) {
        // One UPDATE covers every column touched on quit, so a single connection borrow suffices
        // regardless of the SQL dialect (all values are bound as statement parameters).
        UpdateValues.Builder<ColumnContext> values = with(AuthMeColumns.LAST_IP, auth.getLastIp())
            .and(AuthMeColumns.LAST_LOGIN, auth.getLastLogin())
            .and(AuthMeColumns.NICK_NAME, auth.getRealName())
            .and(AuthMeColumns.IS_LOGGED, 0)
            .and(AuthMeColumns.HAS_SESSION, 0);
        if (auth.getWorld() != null) {
            values.and(AuthMeColumns.LOCATION_X, auth.getQuitLocX())
                .and(AuthMeColumns.LOCATION_Y, auth.getQuitLocY())
                .and(AuthMeColumns.LOCATION_Z, auth.getQuitLocZ())
                .and(AuthMeColumns.LOCATION_WORLD, auth.getWorld())
                .and(AuthMeColumns.LOCATION_YAW, auth.getYaw())
                .and(AuthMeColumns.LOCATION_PITCH, auth.getPitch());
        }
        return columnsHandler.update(auth.getNickname(), values.build());
    }

    @Override
    public boolean updatePassword(PlayerAuth auth) {
        return updatePassword(auth.getNickname(), auth.getPassword());
    }

    @Override
    public boolean updatePassword(String user, HashedPassword password) {
        return columnsHandler.update(user,
            with(AuthMeColumns.PASSWORD, password.getHash())
            .and(AuthMeColumns.SALT, password.getSalt()).build());
    }

    @Override
    public boolean updateQuitLoc(PlayerAuth auth) {
        return columnsHandler.update(auth,
            AuthMeColumns.LOCATION_X, AuthMeColumns.LOCATION_Y, AuthMeColumns.LOCATION_Z,
            AuthMeColumns.LOCATION_WORLD, AuthMeColumns.LOCATION_YAW, AuthMeColumns.LOCATION_PITCH);
    }

    @Override
    public List<String> getAllAuthsByIp(String ip) {
        return retrieveNames(eq(AuthMeColumns.LAST_IP, ip));
    }

    @Override
    public int countAuthsByEmail(String email) {
        return getReadColumnsHandler().count(eqIgnoreCase(AuthMeColumns.EMAIL, email));
    }

    @Override
    public boolean updateEmail(PlayerAuth auth) {
        return columnsHandler.update(auth, AuthMeColumns.EMAIL);
    }

    @Override
    public boolean isLogged(String user) {
        return isFlagSet(user, AuthMeColumns.IS_LOGGED);
    }

    @Override
    public void setLogged(String user) {
        columnsHandler.update(user, AuthMeColumns.IS_LOGGED, 1);
    }

    @Override
    public void setUnlogged(String user) {
        columnsHandler.update(user, AuthMeColumns.IS_LOGGED, 0);
    }

    @Override
    public void grantSession(String user) {
        columnsHandler.update(user, AuthMeColumns.HAS_SESSION, 1);
    }

    @Override
    public void revokeSession(String user) {
        columnsHandler.update(user, AuthMeColumns.HAS_SESSION, 0);
    }

    @Override
    public void purgeLogged() {
        columnsHandler.update(eq(AuthMeColumns.IS_LOGGED, 1), AuthMeColumns.IS_LOGGED, 0);
    }

    @Override
    public int getAccountsRegistered() {
        return getReadColumnsHandler().count(new AlwaysTruePredicate<>());
    }

    @Override
    public boolean updatePremiumUuid(PlayerAuth auth) {
        return columnsHandler.update(auth, AuthMeColumns.PREMIUM_UUID);
    }

    @Override
    public List<String> getPremiumUsernames() {
        return retrieveNames(isNotNull(AuthMeColumns.PREMIUM_UUID));
    }

    @Override
    public boolean updateRealName(String user, String realName) {
        return columnsHandler.update(user, AuthMeColumns.NICK_NAME, realName);
    }

    @Override
    public DataSourceValue<String> getEmail(String user) {
        try {
            return getReadColumnsHandler().retrieve(user, AuthMeColumns.EMAIL);
        } catch (SQLException e) {
            logSqlException(e);
            return DataSourceValueImpl.unknownRow();
        }
    }

    /** Returns the names of all rows matching the given predicate, or an empty list on SQL errors. */
    private List<String> retrieveNames(Predicate<ColumnContext> predicate) {
        try {
            return getReadColumnsHandler().retrieve(predicate, AuthMeColumns.NAME);
        } catch (SQLException e) {
            logSqlException(e);
            return Collections.emptyList();
        }
    }

    /** Reads the first column of the given query into the supplied collection; parameters stay primitive. */
    private static <T extends Collection<String>> T readStringColumn(Connection con, String sql,
            int parameterCount, long parameter, T values) throws SQLException {
        try (PreparedStatement pst = con.prepareStatement(sql)) {
            for (int i = 1; i <= parameterCount; i++) {
                pst.setLong(i, parameter);
            }
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) {
                    values.add(rs.getString(1));
                }
            }
        }
        return values;
    }

    /** Reads the names of all records to purge; the caller keeps ownership of the connection. */
    protected Set<String> findRecordsToPurge(Connection con, String sql, long until) throws SQLException {
        return readStringColumn(con, sql, 2, until, new HashSet<String>());
    }

    /**
     * Deletes all records whose names are in the given collection; the caller keeps ownership of the connection.
     * The batch is atomic: a failed delete must not leave only part of the records purged.
     */
    protected void deleteRecords(Connection con, String sql, Collection<String> names) throws SQLException {
        if (names.isEmpty()) return;
        SqlDataSourceUtils.runInTransaction(con, () -> {
            try (PreparedStatement pst = con.prepareStatement(sql)) {
                for (String name : names) {
                    pst.setString(1, name.toLowerCase(Locale.ROOT));
                    pst.addBatch();
                }
                pst.executeBatch();
            }
        });
    }

    /** Reads the real names of logged-in players with an empty email address. */
    protected List<String> findLoggedWithEmptyMail(Connection con, String sql) throws SQLException {
        return readStringColumn(con, sql, 0, 0, new ArrayList<String>());
    }

    /** Updates the TOTP key of the given user. */
    protected boolean updateTotpKey(Connection con, String sql, String user, String totpKey) throws SQLException {
        try (PreparedStatement pst = con.prepareStatement(sql)) {
            pst.setString(1, totpKey);
            pst.setString(2, user.toLowerCase(Locale.ROOT));
            return pst.executeUpdate() > 0;
        }
    }

    /** Adds a column with the given definition to this data source's table. */
    protected void addColumn(Statement st, String column, String definition) throws SQLException {
        alterTable(st, "ADD COLUMN " + column + " " + definition);
    }

    /** Adds a column with the given definition to this data source's table if it is not there yet. */
    protected void addColumnIfAbsent(DatabaseMetaData md, Statement st, String column, String definition)
        throws SQLException {
        if (isColumnMissing(md, column)) addColumn(st, column, definition);
    }

    /**
     * Creates single-column indexes for the columns used in the queries of this data source, unless an index
     * already covers them. The check keeps startup idempotent for existing databases. An index failure is
     * reported but does not abort the remaining setup: every index is independent of the others.
     *
     * @param md the database metadata used to detect existing indexes
     * @param st the statement to create the indexes with
     * @param catalog the catalog to inspect, or null for the default one
     * @param logger logger for creation and failure messages
     */
    protected void ensureIndexes(DatabaseMetaData md, Statement st, String catalog, ConsoleLogger logger) {
        String[] columns = {col.LAST_IP, col.LAST_LOGIN, col.EMAIL, col.IS_LOGGED, col.PREMIUM_UUID,
            col.REGISTRATION_DATE};
        Set<String> indexedColumns = null;
        for (String column : columns) {
            if (column == null || column.isEmpty()) {
                continue;
            }
            try {
                if (indexedColumns == null) {
                    indexedColumns = SqlDataSourceUtils.getIndexedColumns(md, catalog, tableName);
                }
                if (indexedColumns.contains(column.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                String indexName = "idx_" + tableName + "_" + column;
                st.executeUpdate("CREATE INDEX " + indexName + " ON " + tableName + " (" + column + ")");
                logger.info("Created index " + indexName + " on column " + column);
            } catch (SQLException e) {
                logger.warning("Could not index column '" + column + "' of " + tableName
                    + "; queries on it will scan the table: " + e.getMessage());
            }
        }
    }

    /** Adds the configured UUID columns to the table when they are not there yet. */
    protected void addUuidColumnsIfAbsent(DatabaseMetaData md, Statement st) throws SQLException {
        if (!col.PLAYER_UUID.isEmpty()) addColumnIfAbsent(md, st, col.PLAYER_UUID, "VARCHAR(36)");
        if (!col.PREMIUM_UUID.isEmpty()) addColumnIfAbsent(md, st, col.PREMIUM_UUID, "VARCHAR(36)");
    }

    /** Executes an ALTER TABLE statement against this data source's table. */
    protected void alterTable(Statement st, String alteration) throws SQLException {
        st.executeUpdate("ALTER TABLE " + tableName + " " + alteration);
    }

    /** Returns whether the given column is absent from the table metadata. */
    protected abstract boolean isColumnMissing(DatabaseMetaData metaData, String columnName) throws SQLException;

    /** Returns whether the given integer flag column is set to 1 for the user. */
    private boolean isFlagSet(String user, DataSourceColumn<Integer> column) {
        try {
            DataSourceValue<Integer> result = getReadColumnsHandler().retrieve(user, column);
            return result.rowExists() && result.getValue() != null && result.getValue() == 1;
        } catch (SQLException e) {
            logSqlException(e);
            return false;
        }
    }

    abstract String getJdbcUrl(String host, String port, String database);
}
