package fr.xephi.authme.datasource;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockMakers;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/**
 * Verifies that the migration uses the connection opened by the reload, not the closed one it replaced.
 */
class SqLiteMigraterConnectionTest {

    @TempDir
    File dataFolder;

    @Test
    void shouldReReadConnectionAfterReload() throws Exception {
        TestHelper.setupLogger();
        Settings settings = mockSettings();
        new File(dataFolder, "authme.db").createNewFile();

        SQLite sqLite = mock(SQLite.class, withSettings().mockMaker(MockMakers.INLINE));
        Connection beforeReload = mock(Connection.class);
        Connection afterReload = mock(Connection.class);
        Statement rename = mock(Statement.class);
        Statement copy = mock(Statement.class);
        given(sqLite.currentConnection()).willReturn(beforeReload, afterReload);
        given(beforeReload.createStatement()).willReturn(rename);
        given(afterReload.createStatement()).willReturn(copy);
        given(afterReload.getAutoCommit()).willReturn(true);

        new SqLiteMigrater(settings, dataFolder).performMigration(sqLite);

        verify(rename).execute("ALTER TABLE authme RENAME TO tmp_authme;");
        verify(sqLite).reload();
        verify(copy).executeUpdate(contains("INSERT INTO authme"));
        verify(copy).execute("DROP TABLE tmp_authme;");
        verify(afterReload).setAutoCommit(false);
        verify(afterReload).commit();
        verify(afterReload).setAutoCommit(true);
    }

    @Test
    void shouldRollBackTheCopyWhenItFails() throws Exception {
        TestHelper.setupLogger();
        Settings settings = mockSettings();
        new File(dataFolder, "authme.db").createNewFile();

        SQLite sqLite = mock(SQLite.class, withSettings().mockMaker(MockMakers.INLINE));
        Connection beforeReload = mock(Connection.class);
        Connection afterReload = mock(Connection.class);
        Statement rename = mock(Statement.class);
        Statement copy = mock(Statement.class);
        given(sqLite.currentConnection()).willReturn(beforeReload, afterReload);
        given(beforeReload.createStatement()).willReturn(rename);
        given(afterReload.createStatement()).willReturn(copy);
        given(afterReload.getAutoCommit()).willReturn(true);
        given(copy.executeUpdate(contains("INSERT INTO authme"))).willThrow(new SQLException("copy failed"));

        assertThrows(SQLException.class,
            () -> new SqLiteMigrater(settings, dataFolder).performMigration(sqLite));

        verify(afterReload).rollback();
        verify(afterReload).setAutoCommit(true);
        verify(copy, never()).execute("DROP TABLE tmp_authme;");
    }
}
