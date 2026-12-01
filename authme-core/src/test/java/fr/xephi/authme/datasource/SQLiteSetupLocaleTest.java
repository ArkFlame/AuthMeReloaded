package fr.xephi.authme.datasource;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.io.File;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.assertTimestampUsesAsciiDigits;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.withArabicLocale;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * The setup SQL must use ASCII digits regardless of the JVM's default locale.
 */
@ResourceLock(SqlDataSourceTestUtil.DEFAULT_LOCALE_RESOURCE)
class SQLiteSetupLocaleTest {

    @Test
    void shouldWriteRegistrationTimestampWithAsciiDigitsInAnyDefaultLocale() throws Exception {
        TestHelper.setupLogger();
        Settings settings = mockSettings();
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        given(connection.createStatement()).willReturn(statement);
        given(connection.getMetaData()).willReturn(metaData);
        given(metaData.getColumns(any(), any(), anyString(), anyString())).willReturn(mock(ResultSet.class));
        ResultSet noIndexes = mock(ResultSet.class);
        given(noIndexes.next()).willReturn(false);
        given(metaData.getIndexInfo(any(), any(), anyString(), anyBoolean(), anyBoolean()))
            .willReturn(noIndexes);

        withArabicLocale(() -> new SQLite(settings, new File("unused"), connection).setup());

        assertTimestampUsesAsciiDigits(statement);
    }
}
