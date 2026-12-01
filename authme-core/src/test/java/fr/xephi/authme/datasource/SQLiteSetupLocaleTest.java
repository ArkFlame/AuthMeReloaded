package fr.xephi.authme.datasource;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.File;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Locale;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * The setup SQL must use ASCII digits regardless of the JVM's default locale.
 */
class SQLiteSetupLocaleTest {

    @Test
    void shouldWriteRegistrationTimestampWithAsciiDigitsInAnyDefaultLocale() throws Exception {
        TestHelper.setupLogger();
        Settings settings = mock(Settings.class);
        TestHelper.returnDefaultsForAllProperties(settings);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        given(connection.createStatement()).willReturn(statement);
        given(connection.getMetaData()).willReturn(metaData);
        given(metaData.getColumns(any(), any(), anyString(), anyString())).willReturn(mock(ResultSet.class));

        Locale previous = Locale.getDefault();
        Locale.setDefault(new Locale("ar", "SA", "u-nu-arab"));
        try {
            new SQLite(settings, new File("unused"), connection).setup();
        } finally {
            Locale.setDefault(previous);
        }

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(statement, atLeastOnce()).executeUpdate(sql.capture());
        String update = sql.getAllValues().stream()
            .filter(value -> value.startsWith("UPDATE "))
            .findFirst().orElseThrow(() -> new IllegalStateException("No registration date UPDATE was executed"));
        assertThat(update, matchesPattern("UPDATE authme SET \\w+ = [0-9]+;"));
    }
}
