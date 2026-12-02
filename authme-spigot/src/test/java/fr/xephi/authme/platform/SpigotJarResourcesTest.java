package fr.xephi.authme.platform;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

/**
 * Checks the resources and bytecode levels that the single authme-spigot jar depends on: the adapter service file,
 * the JDBC drivers shaded for the default and optional backends, and the Java 8 base versus Java 17/21 adapter split.
 */
class SpigotJarResourcesTest {

    private static final String ADAPTER_SERVICE = "META-INF/services/fr.xephi.authme.platform.PlatformAdapter";
    private static final int JAVA_8_MAJOR = 52;
    private static final int JAVA_21_MAJOR = 65;

    @Test
    void shouldListAdaptersFromMostSpecificToSpigot18Fallback() throws IOException {
        List<String> entries = readServiceEntries(ADAPTER_SERVICE);
        assertThat(entries, contains(
            "fr.xephi.authme.platform.FoliaPlatformAdapter",
            "fr.xephi.authme.platform.PaperPlatformAdapter",
            "fr.xephi.authme.platform.Spigot121PlatformAdapter",
            "fr.xephi.authme.platform.SpigotLegacyPlatformAdapter",
            "fr.xephi.authme.platform.SpigotPlatformAdapter"));
    }

    @Test
    void shouldFindEveryAdapterClassOnTheClasspath() throws Exception {
        for (String entry : readServiceEntries(ADAPTER_SERVICE)) {
            Class<?> clazz = Class.forName(entry, false, getClass().getClassLoader());
            assertThat(PlatformAdapter.class.isAssignableFrom(clazz), equalTo(true));
        }
    }

    @Test
    void shouldLoadJdbcDriversForSupportedBackends() throws ClassNotFoundException {
        for (String driver : List.of("org.sqlite.JDBC", "com.mysql.cj.jdbc.Driver",
            "org.mariadb.jdbc.Driver", "org.postgresql.Driver")) {
            Class.forName(driver, false, getClass().getClassLoader());
        }
    }

    @Test
    void shouldRegisterSqliteAsJavaSqlDriverServiceProvider() throws IOException {
        List<String> drivers = new ArrayList<>();
        for (URL url : Collections.list(getClass().getClassLoader().getResources("META-INF/services/java.sql.Driver"))) {
            drivers.addAll(readLines(url.openStream()));
        }
        assertThat(drivers, hasItem("org.sqlite.JDBC"));
    }

    @Test
    void shouldCompileBaseAdaptersAndCoreToJava8Bytecode() throws IOException {
        for (String name : List.of(
            "fr.xephi.authme.platform.SpigotPlatformAdapter",
            "fr.xephi.authme.platform.SpigotLegacyPlatformAdapter",
            "fr.xephi.authme.platform.AbstractSpigotPlatformAdapter",
            "fr.xephi.authme.AuthMe")) {
            assertThat(name, majorVersion(name), equalTo(JAVA_8_MAJOR));
        }
    }

    @Test
    void shouldCompileModernAdaptersToJava21Bytecode() throws IOException {
        for (String name : List.of(
            "fr.xephi.authme.platform.PaperPlatformAdapter",
            "fr.xephi.authme.platform.FoliaPlatformAdapter",
            "fr.xephi.authme.platform.Spigot121PlatformAdapter")) {
            assertThat(name, majorVersion(name), equalTo(JAVA_21_MAJOR));
            assertThat(name, majorVersion(name), not(equalTo(JAVA_8_MAJOR)));
        }
    }

    private static int majorVersion(String className) throws IOException {
        try (InputStream in = SpigotJarResourcesTest.class.getClassLoader()
            .getResourceAsStream(className.replace('.', '/') + ".class")) {
            if (in == null) {
                throw new IllegalStateException("Missing class file for " + className);
            }
            DataInputStream data = new DataInputStream(in);
            data.readInt(); // magic
            data.readUnsignedShort(); // minor
            return data.readUnsignedShort();
        }
    }

    private static List<String> readServiceEntries(String resource) throws IOException {
        List<String> entries = new ArrayList<>();
        for (URL url : Collections.list(SpigotJarResourcesTest.class.getClassLoader().getResources(resource))) {
            for (String line : readLines(url.openStream())) {
                String entry = line.trim();
                if (!entry.isEmpty() && !entry.startsWith("#")) {
                    entries.add(entry);
                }
            }
        }
        return entries;
    }

    private static List<String> readLines(InputStream in) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            List<String> lines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
            return lines;
        }
    }
}
