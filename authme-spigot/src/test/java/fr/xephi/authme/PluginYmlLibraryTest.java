package fr.xephi.authme;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that the Spigot plugin descriptor declares the default SQLite backend's driver.
 */
public class PluginYmlLibraryTest {

    @Test
    public void shouldDeclareSqliteJdbcLibrary() throws IOException {
        String pluginYml;
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml must be available as a test resource");
            pluginYml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertTrue(pluginYml.contains("org.xerial:sqlite-jdbc:"),
            "plugin.yml libraries must include the SQLite JDBC driver");
    }
}
