package fr.xephi.authme;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Checks that the Spigot descriptor does not depend on the Paper-only {@code libraries} key.
 *
 * <p>Plain Spigot ignores {@code libraries}, so every runtime library (ConfigMe, HikariCP, the
 * JDBC drivers, BouncyCastle, ...) is shaded into the jar instead. Keeping a {@code libraries} list
 * would also load those classes twice on Paper.
 */
public class PluginYmlLibraryTest {

    @Test
    public void shouldNotDeclareLibrariesSection() throws IOException {
        String pluginYml;
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml must be available as a test resource");
            pluginYml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertFalse(pluginYml.contains("\nlibraries:"),
            "plugin.yml must not declare a libraries section; runtime libraries are shaded into the jar");
    }
}
