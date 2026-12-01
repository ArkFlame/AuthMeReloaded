package fr.xephi.authme.datasource;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.util.UuidUtils;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Utilities for SQL data sources.
 */
public final class SqlDataSourceUtils {

    private static final ConsoleLogger logger = ConsoleLoggerFactory.get(SqlDataSourceUtils.class);

    private static final AuthColumn[] ALL_COLUMNS = AuthColumn.values();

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
     * <p>
     * This convenience overload resolves the column indexes for every call. Callers that map more than
     * one row from the same result set should resolve the indexes once via
     * {@link #resolveColumnIndexes(ResultSet, Columns)} and use the overload accepting them.
     *
     * @param row the result set positioned on the row to read
     * @param col the configured column names
     * @param includeGroup whether to read the group column
     * @return the player auth built from the row
     * @throws SQLException if the row cannot be read
     */
    public static PlayerAuth buildAuthFromResultSet(ResultSet row, Columns col, boolean includeGroup)
        throws SQLException {
        return buildAuthFromResultSet(row, col, resolveColumnIndexes(row, col), includeGroup);
    }

    /**
     * Resolves the column positions of a result set. The returned indexes are bound to this result set
     * and remain valid for all its rows; resolve them once per result-set mapping operation. They must
     * not be reused with a different result set, even when that result set reports itself as equal.
     *
     * @param row the result set whose metadata to read
     * @param col the configured column names
     * @return the resolved column indexes for this result set
     * @throws SQLException if the metadata cannot be read
     */
    static ColumnIndexes resolveColumnIndexes(ResultSet row, Columns col) throws SQLException {
        return ColumnIndexes.resolve(row, col);
    }

    /**
     * Builds a {@link PlayerAuth} from the current row using previously resolved column indexes.
     *
     * @param row the result set positioned on the row to read
     * @param col the configured column names
     * @param indexes the indexes resolved from this same result set
     * @param includeGroup whether to read the group column
     * @return the player auth built from the row
     * @throws SQLException if the row cannot be read
     */
    static PlayerAuth buildAuthFromResultSet(ResultSet row, Columns col, ColumnIndexes indexes,
                                             boolean includeGroup) throws SQLException {
        String salt = indexes.getString(row, AuthColumn.SALT);
        int group = -1;
        if (includeGroup && !col.GROUP.isEmpty()) {
            group = indexes.getInt(row, AuthColumn.GROUP, -1);
        }
        String uuidValue = indexes.getString(row, AuthColumn.PLAYER_UUID);
        UUID uuid = uuidValue == null ? null : UuidUtils.parseUuidSafely(uuidValue);
        String premiumUuidValue = indexes.getString(row, AuthColumn.PREMIUM_UUID);
        UUID premiumUuid = premiumUuidValue == null ? null : UuidUtils.parseUuidSafely(premiumUuidValue);

        return PlayerAuth.builder()
            .name(indexes.getString(row, AuthColumn.NAME))
            .realName(indexes.getString(row, AuthColumn.REAL_NAME))
            .password(indexes.getString(row, AuthColumn.PASSWORD), salt)
            .totpKey(indexes.getString(row, AuthColumn.TOTP_KEY))
            .lastLogin(indexes.getNullableLong(row, AuthColumn.LAST_LOGIN))
            .lastIp(indexes.getString(row, AuthColumn.LAST_IP))
            .email(indexes.getString(row, AuthColumn.EMAIL))
            .registrationDate(indexes.getLong(row, AuthColumn.REGISTRATION_DATE))
            .registrationIp(indexes.getString(row, AuthColumn.REGISTRATION_IP))
            .groupId(group)
            .locWorld(indexes.getString(row, AuthColumn.LASTLOC_WORLD))
            .locX(indexes.getDouble(row, AuthColumn.LASTLOC_X))
            .locY(indexes.getDouble(row, AuthColumn.LASTLOC_Y))
            .locZ(indexes.getDouble(row, AuthColumn.LASTLOC_Z))
            .locYaw(indexes.getFloat(row, AuthColumn.LASTLOC_YAW))
            .locPitch(indexes.getFloat(row, AuthColumn.LASTLOC_PITCH))
            .uuid(uuid)
            .premiumUuid(premiumUuid)
            .build();
    }

    private enum AuthColumn {
        NAME, REAL_NAME, PASSWORD, SALT, TOTP_KEY, LAST_IP, LAST_LOGIN, GROUP,
        LASTLOC_X, LASTLOC_Y, LASTLOC_Z, LASTLOC_WORLD, LASTLOC_YAW, LASTLOC_PITCH,
        EMAIL, REGISTRATION_DATE, REGISTRATION_IP, PLAYER_UUID, PREMIUM_UUID
    }

    /**
     * Resolved column positions of a result set. A positive value is a JDBC index, 0 marks a column that is
     * absent from this schema (its value falls back to the default), and -1 requests a name lookup for
     * drivers that do not expose metadata.
     */
    static final class ColumnIndexes {

        private final int[] positions;
        private final String[] names;

        private ColumnIndexes(int[] positions, String[] names) {
            this.positions = positions;
            this.names = names;
        }

        static ColumnIndexes resolve(ResultSet row, Columns col) throws SQLException {
            String[] names = columnNames(col);
            ResultSetMetaData metaData;
            try {
                metaData = row.getMetaData();
            } catch (SQLException e) {
                logger.fine("Could not read result set metadata; using column name lookups");
                return new ColumnIndexes(filled(names.length, -1), names);
            }
            if (metaData == null) {
                logger.fine("Result set has no metadata; using column name lookups");
                return new ColumnIndexes(filled(names.length, -1), names);
            }
            Map<String, Integer> byLabel = new HashMap<>();
            try {
                int count = metaData.getColumnCount();
                for (int i = 1; i <= count; ++i) {
                    addLabel(byLabel, metaData.getColumnLabel(i), i);
                    addLabel(byLabel, metaData.getColumnName(i), i);
                }
            } catch (SQLException e) {
                logger.fine("Could not read column labels; using column name lookups");
                return new ColumnIndexes(filled(names.length, -1), names);
            }
            return fromLabels(names, byLabel);
        }

        private static ColumnIndexes fromLabels(String[] names, Map<String, Integer> byLabel) {
            int[] positions = new int[names.length];
            StringBuilder missing = new StringBuilder();
            for (int i = 0; i < names.length; ++i) {
                String name = names[i];
                if (name.isEmpty()) {
                    positions[i] = 0;
                    continue;
                }
                Integer index = byLabel.get(name.toLowerCase(Locale.ROOT));
                positions[i] = index == null ? 0 : index;
                if (index == null && ALL_COLUMNS[i] != AuthColumn.GROUP) {
                    if (missing.length() > 0) {
                        missing.append(", ");
                    }
                    missing.append(name);
                }
            }
            if (missing.length() > 0) {
                logger.fine("Columns absent from result set; using defaults: " + missing);
            }
            return new ColumnIndexes(positions, names);
        }

        private static void addLabel(Map<String, Integer> byLabel, String label, int index) {
            if (label != null) {
                byLabel.putIfAbsent(label.toLowerCase(Locale.ROOT), index);
            }
        }

        private static int[] filled(int length, int value) {
            int[] result = new int[length];
            Arrays.fill(result, value);
            return result;
        }

        private static String[] columnNames(Columns col) {
            return new String[]{
                col.NAME, col.REAL_NAME, col.PASSWORD, col.SALT, col.TOTP_KEY, col.LAST_IP, col.LAST_LOGIN,
                col.GROUP, col.LASTLOC_X, col.LASTLOC_Y, col.LASTLOC_Z, col.LASTLOC_WORLD, col.LASTLOC_YAW,
                col.LASTLOC_PITCH, col.EMAIL, col.REGISTRATION_DATE, col.REGISTRATION_IP, col.PLAYER_UUID,
                col.PREMIUM_UUID
            };
        }

        private int position(AuthColumn column) {
            return positions[column.ordinal()];
        }

        String getString(ResultSet row, AuthColumn column) throws SQLException {
            int index = position(column);
            if (index == 0) {
                return null;
            }
            return index > 0 ? row.getString(index) : row.getString(names[column.ordinal()]);
        }

        int getInt(ResultSet row, AuthColumn column, int fallback) throws SQLException {
            int index = position(column);
            if (index == 0) {
                return fallback;
            }
            return index > 0 ? row.getInt(index) : row.getInt(names[column.ordinal()]);
        }

        long getLong(ResultSet row, AuthColumn column) throws SQLException {
            int index = position(column);
            if (index == 0) {
                return 0;
            }
            return index > 0 ? row.getLong(index) : row.getLong(names[column.ordinal()]);
        }

        double getDouble(ResultSet row, AuthColumn column) throws SQLException {
            int index = position(column);
            if (index == 0) {
                return 0;
            }
            return index > 0 ? row.getDouble(index) : row.getDouble(names[column.ordinal()]);
        }

        float getFloat(ResultSet row, AuthColumn column) throws SQLException {
            int index = position(column);
            if (index == 0) {
                return 0;
            }
            return index > 0 ? row.getFloat(index) : row.getFloat(names[column.ordinal()]);
        }

        Long getNullableLong(ResultSet row, AuthColumn column) throws SQLException {
            int index = position(column);
            if (index == 0) {
                return null;
            }
            long value = index > 0 ? row.getLong(index) : row.getLong(names[column.ordinal()]);
            return row.wasNull() ? null : value;
        }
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
