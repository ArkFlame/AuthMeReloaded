package fr.xephi.authme.datasource;

import fr.xephi.authme.TestHelper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.sql.Statement;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.assertTimestampUsesAsciiDigits;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.withArabicLocale;
import static org.mockito.Mockito.mock;

@ResourceLock(SqlDataSourceTestUtil.DEFAULT_LOCALE_RESOURCE)
class MySqlMigraterTest {

    @Test
    void shouldWriteTheRegistrationTimestampWithAsciiDigitsInAnyDefaultLocale() throws Exception {
        TestHelper.setupLogger();
        Statement st = mock(Statement.class);

        withArabicLocale(() ->
            MySqlMigrater.addRegistrationDateColumn(st, "authme", new Columns(mockSettings())));

        assertTimestampUsesAsciiDigits(st);
    }
}
