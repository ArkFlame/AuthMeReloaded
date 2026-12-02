package fr.xephi.authme;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Inspects the shaded Spigot jar, when it has been built, to guarantee plain Spigot can start:
 * every runtime library must be bundled and no test library may leak into the artifact.
 *
 * <p>The {@code test} phase normally runs before {@code package}, so a clean build skips this test;
 * it runs after {@code mvn package} (and in the release verification) where the jar exists.
 */
public class PackagingTest {

    private static final List<String> REQUIRED_ENTRIES = List.of(
        "fr/xephi/authme/libs/ch/jalu/configme/SettingsManager.class",
        "fr/xephi/authme/libs/ch/jalu/injector/Injector.class",
        "fr/xephi/authme/libs/ch/jalu/datasourcecolumns/Column.class",
        "fr/xephi/authme/libs/com/zaxxer/hikari/HikariDataSource.class",
        "fr/xephi/authme/libs/org/slf4j/LoggerFactory.class",
        "org/sqlite/JDBC.class",
        "com/mysql/cj/jdbc/Driver.class",
        "org/mariadb/jdbc/Driver.class",
        "org/postgresql/Driver.class",
        "fr/xephi/authme/libs/org/bouncycastle/crypto/generators/Argon2BytesGenerator.class",
        "fr/xephi/authme/libs/com/maxmind/geoip2/DatabaseReader.class",
        "fr/xephi/authme/libs/com/warrenstrange/googleauth/GoogleAuthenticator.class",
        "org/apache/commons/mail/Email.class",
        "javax/mail/Session.class",
        "fr/xephi/authme/libs/org/bstats/bukkit/Metrics.class",
        "fr/xephi/authme/libs/net/ricecode/similarity/SimilarityStrategy.class");

    private static final List<String> FORBIDDEN_FRAGMENTS = List.of(
        "org/junit/", "org/mockito/", "org/hamcrest/", "org/opentest4j/");

    @Test
    public void shouldShadeLibrariesAndDeclareManifest() throws IOException {
        Path jar = findShadedJar();
        Assumptions.assumeTrue(jar != null, "shaded jar not built yet; run mvn package first");

        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (String required : REQUIRED_ENTRIES) {
                assertNotNull(zip.getEntry(required), "shaded jar must contain " + required);
            }
            try (Stream<? extends ZipEntry> entries = zip.stream()) {
                List<String> leaked = entries.map(ZipEntry::getName)
                    .filter(name -> FORBIDDEN_FRAGMENTS.stream().anyMatch(name::contains))
                    .collect(Collectors.toList());
                assertTrue(leaked.isEmpty(), "test libraries leaked into the jar: " + leaked);
            }
        }

        try (JarFile jarFile = new JarFile(jar.toFile())) {
            Manifest manifest = jarFile.getManifest();
            assertNotNull(manifest, "shaded jar must have a manifest");
            assertEquals("true", manifest.getMainAttributes().getValue("Multi-Release"),
                "manifest must declare Multi-Release");
            assertNotNull(manifest.getMainAttributes().getValue("Implementation-Title"),
                "manifest must declare Implementation-Title");
            assertNotNull(manifest.getMainAttributes().getValue("Implementation-Version"),
                "manifest must declare Implementation-Version");
        }
    }

    private static Path findShadedJar() throws IOException {
        Path target = Path.of("target");
        if (!Files.isDirectory(target)) {
            return null;
        }
        // Lifecycle guard: the test phase runs before package, so any jar in target may be left
        // over from an earlier build. Only inspect a jar newer than every packaging input;
        // otherwise treat it as stale, as if it had not been built at all, and skip the test.
        long inputsBuiltAt = newestInputTime();
        try (Stream<Path> files = Files.list(target)) {
            return files
                .filter(path -> path.getFileName().toString().endsWith("-Spigot.jar"))
                .filter(path -> !path.getFileName().toString().contains("-Spigot-1.8"))
                .filter(path -> isNewerThan(path, inputsBuiltAt))
                .findFirst()
                .orElse(null);
        }
    }

    /** Modification time of the most recently changed packaging input (pom.xml and main sources). */
    private static long newestInputTime() throws IOException {
        long newest = Files.getLastModifiedTime(Path.of("pom.xml")).toMillis();
        try (Stream<Path> inputs = Files.walk(Path.of("src/main"))) {
            for (Path input : (Iterable<Path>) inputs::iterator) {
                newest = Math.max(newest, Files.getLastModifiedTime(input).toMillis());
            }
        }
        return newest;
    }

    private static boolean isNewerThan(Path jar, long epochMillis) {
        try {
            return Files.getLastModifiedTime(jar).toMillis() > epochMillis;
        } catch (IOException e) {
            return false;
        }
    }
}
