package fr.xephi.authme.datasource;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.util.UuidUtils;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Utilities for SQL data sources.
 */
public final class SqlDataSourceUtils {

    private static final ConsoleLogger logger = ConsoleLoggerFactory.get(SqlDataSourceUtils.class);

    private SqlDataSourceUtils() {
    }

    /**
     * Logs a SQL exception.
     *
     * @param e the exception to log
     */
    public static void logSqlException(SQLException e) {
        logger.logException("Error during SQL operation:", e);
    }

    /**
     * Runs a group of statements in one transaction, restoring the connection's original auto-commit mode.
     * If the connection was already in a transaction the caller keeps ownership of it and no commit is issued.
     * A failed rollback leaves the connection in an unknown state, so it is discarded instead of being
     * returned to the pool with a possible partially applied change.
     *
     * @param con the connection to use
     * @param action the statements to run
     * @throws SQLException if a statement, commit or rollback fails
     */
    static void runInTransaction(Connection con, SqlAction action) throws SQLException {
        boolean manageTransaction = con.getAutoCommit();
        if (manageTransaction) {
            con.setAutoCommit(false);
        }
        boolean restoreAutoCommit = false;
        try {
            action.run();
            if (manageTransaction) {
                con.commit();
            }
            restoreAutoCommit = manageTransaction;
        } catch (SQLException e) {
            if (manageTransaction) {
                try {
                    con.rollback();
                    restoreAutoCommit = true;
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                    try {
                        con.close();
                    } catch (SQLException closeFailure) {
                        e.addSuppressed(closeFailure);
                    }
                }
            }
            throw e;
        } finally {
            if (restoreAutoCommit) {
                con.setAutoCommit(true);
            }
        }
    }

    /**
     * Returns the long value of a column, or null when appropriate. This method is necessary because
     * JDBC's {@link ResultSet#getLong} returns {@code 0} if the entry in the database is {@code null}.
     *
     * @param rs the result set to read from
     * @param columnName the name of the column to retrieve
     * @return the value (which may be null)
     */
    public static Long getNullableLong(ResultSet rs, String columnName) throws SQLException {
        long longValue = rs.getLong(columnName);
        return rs.wasNull() ? null : longValue;
    }

    /**
     * Builds a {@link PlayerAuth} from the current row of the given result set. The group id is only
     * read when {@code includeGroup} is true, since SQLite does not define a group column.
     *
     * @param row the result set positioned on the row to read
     * @param col the configured column names
     * @param includeGroup whether to read the group column
     * @return the player auth built from the row
     * @throws SQLException if the row cannot be read
     */
    public static PlayerAuth buildAuthFromResultSet(ResultSet row, Columns col, boolean includeGroup)
        throws SQLException {
        String salt = col.SALT.isEmpty() ? null : row.getString(col.SALT);
        int group = includeGroup && !col.GROUP.isEmpty() ? row.getInt(col.GROUP) : -1;
        UUID uuid = col.PLAYER_UUID.isEmpty()
            ? null : UuidUtils.parseUuidSafely(row.getString(col.PLAYER_UUID));
        UUID premiumUuid = col.PREMIUM_UUID.isEmpty()
            ? null : UuidUtils.parseUuidSafely(row.getString(col.PREMIUM_UUID));

        return PlayerAuth.builder()
            .name(row.getString(col.NAME))
            .realName(row.getString(col.REAL_NAME))
            .password(row.getString(col.PASSWORD), salt)
            .totpKey(row.getString(col.TOTP_KEY))
            .lastLogin(getNullableLong(row, col.LAST_LOGIN))
            .lastIp(row.getString(col.LAST_IP))
            .email(row.getString(col.EMAIL))
            .registrationDate(row.getLong(col.REGISTRATION_DATE))
            .registrationIp(row.getString(col.REGISTRATION_IP))
            .groupId(group)
            .locWorld(row.getString(col.LASTLOC_WORLD))
            .locX(row.getDouble(col.LASTLOC_X))
            .locY(row.getDouble(col.LASTLOC_Y))
            .locZ(row.getDouble(col.LASTLOC_Z))
            .locYaw(row.getFloat(col.LASTLOC_YAW))
            .locPitch(row.getFloat(col.LASTLOC_PITCH))
            .uuid(uuid)
            .premiumUuid(premiumUuid)
            .build();
    }

    /**
     * Returns whether the given column is absent from the table's metadata.
     *
     * @param metaData the database meta data
     * @param catalog the catalog to look in, or null for the default one
     * @param tableName the name of the table in which the column would be
     * @param columnName the name of the column to check
     * @return true if no metadata entry exists for the column
     */
    public static boolean isColumnMissing(DatabaseMetaData metaData, String catalog, String tableName,
                                          String columnName) throws SQLException {
        try (ResultSet rs = metaData.getColumns(catalog, null, tableName, columnName)) {
            return !rs.next();
        }
    }

    /**
     * Returns whether any index of the table covers the given column. Column names are compared
     * case-insensitively because metadata casing differs across SQL dialects.
     *
     * @param metaData the database meta data
     * @param catalog the catalog to look in, or null for the default one
     * @param tableName the name of the table
     * @param columnName the name of the column to check
     * @return true if an index (including the primary key) contains the column
     */
    public static boolean isColumnIndexed(DatabaseMetaData metaData, String catalog, String tableName,
                                          String columnName) throws SQLException {
        return getIndexedColumns(metaData, catalog, tableName).contains(columnName.toLowerCase(Locale.ROOT));
    }

    /**
     * Reads the columns covered by the table's indexes once. Callers checking several columns should read
     * this set once per table and reuse it instead of asking the database metadata for every column.
     *
     * @param metaData the database meta data
     * @param catalog the catalog to look in, or null for the default one
     * @param tableName the name of the table
     * @return the lowercase names of all indexed columns, including primary keys
     * @throws SQLException if the index metadata cannot be read
     */
    public static Set<String> getIndexedColumns(DatabaseMetaData metaData, String catalog, String tableName)
        throws SQLException {
        Set<String> columns = new HashSet<>();
        try (ResultSet rs = metaData.getIndexInfo(catalog, null, tableName, false, false)) {
            while (rs.next()) {
                String columnName = rs.getString("COLUMN_NAME");
                if (columnName != null) {
                    columns.add(columnName.toLowerCase(Locale.ROOT));
                }
            }
        }
        return columns;
    }

    /**
     * Returns whether the given column has a NOT NULL constraint.
     *
     * @param metaData the database meta data
     * @param tableName the name of the table in which the column is
     * @param columnName the name of the column to check
     * @return true if the column is NOT NULL, false otherwise
     */
    public static boolean isNotNullColumn(DatabaseMetaData metaData, String tableName,
                                          String columnName) throws SQLException {
        return readColumnData(metaData, tableName, columnName, "while checking for not-null constraint", rs -> {
            int nullableCode = rs.getInt("NULLABLE");
            if (nullableCode == DatabaseMetaData.columnNullableUnknown) {
                logger.warning("Unknown nullable status for column '" + columnName + "'");
            }
            return nullableCode == DatabaseMetaData.columnNoNulls;
        });
    }

    /**
     * Returns the default value of a column (as per its SQL definition).
     *
     * @param metaData the database meta data
     * @param tableName the name of the table in which the column is
     * @param columnName the name of the column to check
     * @return the default value of the column (may be null)
     */
    public static Object getColumnDefaultValue(DatabaseMetaData metaData, String tableName,
                                               String columnName) throws SQLException {
        return readColumnData(metaData, tableName, columnName, "while checking its default value",
            rs -> rs.getObject("COLUMN_DEF"));
    }

    /**
     * Returns the size of a column (as per its SQL definition).
     *
     * @param metaData the database meta data
     * @param tableName the name of the table in which the column is
     * @param columnName the name of the column to check
     * @return the size of the column
     */
    public static int getColumnSize(DatabaseMetaData metaData, String tableName,
                                    String columnName) throws SQLException {
        return readColumnData(metaData, tableName, columnName, "while checking its size",
            rs -> rs.getInt("COLUMN_SIZE"));
    }

    /**
     * Reads a column's metadata row, closing the result set whether the read succeeds or fails.
     */
    private static <T> T readColumnData(DatabaseMetaData metaData, String tableName, String columnName,
                                        String purpose, ColumnDataReader<T> reader) throws SQLException {
        try (ResultSet rs = metaData.getColumns(null, null, tableName, columnName)) {
            if (!rs.next()) {
                throw new IllegalStateException("Did not find meta data for column '" + columnName + "' " + purpose);
            }
            return reader.read(rs);
        }
    }

    @FunctionalInterface
    private interface ColumnDataReader<T> {

        T read(ResultSet rs) throws SQLException;
    }

    /** A group of schema or statement operations that must succeed or fail together. */
    @FunctionalInterface
    interface SqlAction {

        void run() throws SQLException;
    }
}
