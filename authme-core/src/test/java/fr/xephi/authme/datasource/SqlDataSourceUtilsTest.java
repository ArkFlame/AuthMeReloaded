package fr.xephi.authme.datasource;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import org.hamcrest.Matcher;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.Locale;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.hamcrest.MockitoHamcrest.argThat;

/**
 * Test for {@link SqlDataSourceUtils}.
 */
class SqlDataSourceUtilsTest {

    private Logger logger;

    @BeforeEach
    void initLogger() {
        logger = TestHelper.setupLogger();
    }

    @Test
    void shouldLogException() {
        String msg = "Hocus pocus did not work";
        SQLException ex = new SQLException(msg);

        SqlDataSourceUtils.logSqlException(ex);

        verify(logger).warning(argThat(containsString(msg)));
    }

    @ParameterizedTest(name = "NULLABLE={0} for column {2}")
    @MethodSource("nullableStatusCases")
    void shouldReturnFalseForNullableColumn(int nullableStatus, String tableName, String columnName)
        throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        given(resultSet.getInt("NULLABLE")).willReturn(nullableStatus);
        given(resultSet.next()).willReturn(true);
        DatabaseMetaData metaData = mockMetaData(tableName, columnName, resultSet);

        boolean result = SqlDataSourceUtils.isNotNullColumn(metaData, tableName, columnName);

        assertThat(result, equalTo(false));
    }

    private static Stream<Arguments> nullableStatusCases() {
        return Stream.of(
            Arguments.of(DatabaseMetaData.columnNullable, "data", "category"),
            Arguments.of(DatabaseMetaData.columnNullableUnknown, "comments", "author"));
    }

    @ParameterizedTest(name = "{0} throws for unknown column")
    @MethodSource("unknownColumnOperations")
    void shouldThrowForUnknownColumn(String description, ColumnOperation operation) throws SQLException {
        String tableName = "data";
        String columnName = "unknown";
        ResultSet resultSet = mock(ResultSet.class);
        given(resultSet.next()).willReturn(false);
        DatabaseMetaData metaData = mockMetaData(tableName, columnName, resultSet);

        assertThrows(IllegalStateException.class,
            () -> operation.apply(metaData, tableName, columnName));
    }

    private static Stream<Arguments> unknownColumnOperations() {
        return Stream.of(
            Arguments.of("nullable check", (ColumnOperation) SqlDataSourceUtils::isNotNullColumn),
            Arguments.of("default value retrieval", (ColumnOperation) SqlDataSourceUtils::getColumnDefaultValue));
    }

    @ParameterizedTest(name = "COLUMN_DEF={0}")
    @MethodSource("columnDefaultValues")
    void shouldGetColumnDefaultValue(Object columnDefinition, Matcher<Object> expected) throws SQLException {
        String tableName = "data";
        String columnName = "category";
        ResultSet resultSet = mock(ResultSet.class);
        given(resultSet.getObject("COLUMN_DEF")).willReturn(columnDefinition);
        given(resultSet.next()).willReturn(true);
        DatabaseMetaData metaData = mockMetaData(tableName, columnName, resultSet);

        Object defaultValue = SqlDataSourceUtils.getColumnDefaultValue(metaData, tableName, columnName);

        assertThat(defaultValue, expected);
    }

    private static Stream<Arguments> columnDefaultValues() {
        return Stream.of(
            Arguments.of("Literature", Matchers.<Object>equalTo("Literature")),
            Arguments.of(null, Matchers.<Object>nullValue()));
    }

    @Test
    void shouldResolveColumnIndexesOnceForManyRows() throws SQLException {
        Settings settings = mockSettings();
        Columns col = new Columns(settings);
        ResultSet row = mock(ResultSet.class);
        ResultSetMetaData metaData = mockColumnLabels(row, allColumnNames(col));
        given(row.getString(anyInt())).willAnswer(invocation -> "value-" + invocation.getArgument(0, Integer.class));
        given(row.getLong(anyInt())).willReturn(42L);
        given(row.getInt(anyInt())).willReturn(3);
        given(row.getDouble(anyInt())).willReturn(1.5);
        given(row.getFloat(anyInt())).willReturn(2.5f);
        SqlDataSourceUtils.ColumnIndexes indexes = SqlDataSourceUtils.resolveColumnIndexes(row, col);

        PlayerAuth first = SqlDataSourceUtils.buildAuthFromResultSet(row, col, indexes, true);
        PlayerAuth second = SqlDataSourceUtils.buildAuthFromResultSet(row, col, indexes, true);

        assertThat(first.getNickname(), equalTo("value-1"));
        assertThat(second.getNickname(), equalTo("value-1"));
        verify(row, times(1)).getMetaData();
        verify(metaData, times(1)).getColumnCount();
        verify(row, never()).getString(anyString());
    }

    @Test
    void shouldNotMixIndexesWhenResultSetsCompareEqual() throws SQLException {
        Settings settings = mockSettings();
        Columns col = new Columns(settings);
        ResultSet firstRow = equalsAlwaysTrue(mock(ResultSet.class));
        ResultSet secondRow = equalsAlwaysTrue(mock(ResultSet.class));
        // Same labels in a different order, as a driver returning a differently ordered projection would.
        mockColumnLabels(firstRow, col.NAME, col.PASSWORD);
        mockColumnLabels(secondRow, col.PASSWORD, col.NAME);
        given(firstRow.getString(1)).willReturn("alice");
        given(firstRow.getString(2)).willReturn("secret-a");
        given(secondRow.getString(1)).willReturn("secret-b");
        given(secondRow.getString(2)).willReturn("bob");

        PlayerAuth first = SqlDataSourceUtils.buildAuthFromResultSet(firstRow, col,
            SqlDataSourceUtils.resolveColumnIndexes(firstRow, col), false);
        PlayerAuth second = SqlDataSourceUtils.buildAuthFromResultSet(secondRow, col,
            SqlDataSourceUtils.resolveColumnIndexes(secondRow, col), false);

        assertThat(first.getNickname(), equalTo("alice"));
        assertThat(second.getNickname(), equalTo("bob"));
    }

    @Test
    void shouldUseDefaultsForColumnsMissingFromLegacySchema() throws SQLException {
        Settings settings = mockSettings();
        Columns col = new Columns(settings);
        ResultSet row = mock(ResultSet.class);
        mockColumnLabels(row, col.NAME, col.REAL_NAME, col.PASSWORD, col.REGISTRATION_DATE);
        given(row.getString(anyInt())).willReturn("value");
        given(row.getLong(anyInt())).willReturn(123L);
        given(row.wasNull()).willReturn(false);

        PlayerAuth auth = SqlDataSourceUtils.buildAuthFromResultSet(row, col, true);

        assertThat(auth.getNickname(), equalTo("value"));
        assertThat(auth.getGroupId(), equalTo(-1));
        assertThat(auth.getRegistrationDate(), equalTo(123L));
        assertThat(auth.getTotpKey(), nullValue());
        assertThat(auth.getLastLogin(), nullValue());
        assertThat(auth.getUuid(), nullValue());
        verify(row, never()).getString(anyString());
    }

    @Test
    void shouldFallBackToNameLookupsWithoutMetadata() throws SQLException {
        Settings settings = mockSettings();
        given(settings.getProperty(DatabaseSettings.MYSQL_COL_GROUP)).willReturn("group");
        Columns col = new Columns(settings);
        ResultSet row = mock(ResultSet.class);
        given(row.getMetaData()).willThrow(new SQLException("metadata unavailable"));
        given(row.getString(anyString())).willAnswer(invocation -> invocation.getArgument(0, String.class));
        given(row.getLong(anyString())).willReturn(500L);
        given(row.getInt(anyString())).willReturn(7);
        given(row.wasNull()).willReturn(false);

        PlayerAuth auth = SqlDataSourceUtils.buildAuthFromResultSet(row, col, true);

        assertThat(auth.getNickname(), equalTo(col.NAME.toLowerCase(Locale.ROOT)));
        assertThat(auth.getGroupId(), equalTo(7));
        assertThat(auth.getRegistrationDate(), equalTo(500L));
        verify(row, times(1)).getMetaData();
        verify(row).getString(col.NAME);
    }

    private static ResultSet equalsAlwaysTrue(ResultSet delegate) {
        return (ResultSet) Proxy.newProxyInstance(ResultSet.class.getClassLoader(),
            new Class<?>[]{ResultSet.class}, new java.lang.reflect.InvocationHandler() {
                @Override
                public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                    if ("equals".equals(method.getName()) && method.getParameterCount() == 1) {
                        return true;
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    try {
                        return method.invoke(delegate, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                }
            });
    }

    private static ResultSetMetaData mockColumnLabels(ResultSet row, String... labels) throws SQLException {
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        given(row.getMetaData()).willReturn(metaData);
        given(metaData.getColumnCount()).willReturn(labels.length);
        for (int i = 0; i < labels.length; ++i) {
            given(metaData.getColumnLabel(i + 1)).willReturn(labels[i]);
            given(metaData.getColumnName(i + 1)).willReturn(labels[i]);
        }
        return metaData;
    }

    private static String[] allColumnNames(Columns col) {
        return new String[]{col.NAME, col.REAL_NAME, col.PASSWORD, col.SALT, col.TOTP_KEY, col.LAST_IP,
            col.LAST_LOGIN, col.GROUP, col.LASTLOC_X, col.LASTLOC_Y, col.LASTLOC_Z, col.LASTLOC_WORLD,
            col.LASTLOC_YAW, col.LASTLOC_PITCH, col.EMAIL, col.REGISTRATION_DATE, col.REGISTRATION_IP,
            col.PLAYER_UUID, col.PREMIUM_UUID};
    }

    private static DatabaseMetaData mockMetaData(String tableName, String columnName, ResultSet resultSet)
        throws SQLException {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        given(metaData.getColumns(null, null, tableName, columnName)).willReturn(resultSet);
        return metaData;
    }

    @FunctionalInterface
    private interface ColumnOperation {
        void apply(DatabaseMetaData metaData, String tableName, String columnName) throws SQLException;
    }
}
