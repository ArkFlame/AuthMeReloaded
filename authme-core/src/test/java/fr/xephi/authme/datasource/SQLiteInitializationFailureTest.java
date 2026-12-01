package fr.xephi.authme.datasource;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Verifies that a failed SQLite initialization releases the connection it just opened. */
class SQLiteInitializationFailureTest {

    private static Connection injectedConnection;

    @BeforeEach
    void setupLogger() {
        TestHelper.setupLogger();
    }

    @Test
    void shouldCloseConnectionWhenSetupFails() throws SQLException {
        injectedConnection = mock(Connection.class);
        Settings settings = mockSettings();

        assertThrows(SQLException.class, () -> new SQLite(settings, new File("unused")) {
            @Override
            protected void connect() {
                ReflectionTestUtils.setField(SQLite.class, this, "con", injectedConnection);
            }

            @Override
            protected void setup() throws SQLException {
                throw new SQLException("setup failed");
            }
        });

        verify(injectedConnection).close();
    }
}
