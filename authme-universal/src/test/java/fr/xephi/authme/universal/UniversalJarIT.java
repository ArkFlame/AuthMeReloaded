package fr.xephi.authme.universal;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Verifies the real shaded universal jar after packaging (failsafe, verify phase).
 * Everything is deterministic: no server, no network, only the jar bytes and isolated classloaders.
 */
class UniversalJarIT {

    /** The default test phase runs before packaging: the checks only apply once the shaded jar exists. */
    @BeforeAll
    static void requirePackagedJar() {
        assumeTrue(Files.isRegularFile(prop("universal.jar")), "universal jar not packaged yet; checks run in verify");
    }

    private static final String SPIGOT_MAIN = "fr.xephi.authme.AuthMe";
    private static final String BUNGEE_MAIN = "fr.xephi.authme.bungee.AuthMeBungeePlugin";
    private static final String VELOCITY_MAIN = "fr.xephi.authme.velocity.AuthMeVelocityPlugin";
    private static final String BUNGEE_PKG = "fr/xephi/authme/bungee/";
    private static final String VELOCITY_PKG = "fr/xephi/authme/velocity/";
    private static final String CORE_PKG = "fr/xephi/authme/";
    private static final String LIBS_PKG = "fr/xephi/authme/libs/";

    /** Spigot classes allowed to target Java 21 (the Spigot 1.20.5+ adapter, compiled by compile-java21). */
    private static final Pattern SPIGOT_JAVA21 = Pattern.compile(
        ".*/(Spigot121PlatformAdapter|SpigotDialogHelper|DialogApiAvailability|PlayerSignOpenListener"
            + "|PendingConnectionRegistry|PlayerOpenSignListener|PreJoin[^/]*|[^/]*Paper[^/]*|[^/]*Folia[^/]*)"
            + "(\\$[^/]*)?\\.class$");

    /** Test classes from our packages and test frameworks only; third-party classes such as protobuf keep their names. */
    private static final Pattern TEST_CLASS = Pattern.compile(
        "^fr/xephi/authme/(?!libs/)(.*/)?[^/]*(Test|Tests|IT)(\\$[^/]*)?\\.class$"
            + "|^(org/junit|org/mockito|org/hamcrest|org/opentest4j|org/apiguardian)/");

    private static final Pattern MAIN_LINE = Pattern.compile("(?m)^main:\\s*(\\S+)\\s*$");
    private static final Pattern JSON_MAIN = Pattern.compile("\"main\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern JSON_ID = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");

    private static Path prop(String key) {
        String value = System.getProperty(key);
        assertNotNull(value, "missing system property " + key);
        return Path.of(value).toAbsolutePath().normalize();
    }

    private static int intProp(String key) {
        return Integer.parseInt(System.getProperty(key));
    }

    private static Map<String, byte[]> readEntries(Path jar) {
        Map<String, byte[]> result = new TreeMap<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : java.util.Collections.list(zip.entries())) {
                if (!entry.isDirectory()) {
                    try (InputStream in = zip.getInputStream(entry)) {
                        result.put(entry.getName(), in.readAllBytes());
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + jar, e);
        }
        return result;
    }

    private static int classMajor(byte[] bytes) {
        return ((bytes[6] & 0xFF) << 8) | (bytes[7] & 0xFF);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String stringOf(Map<String, byte[]> entries, String name) {
        byte[] bytes = entries.get(name);
        assertNotNull(bytes, "missing entry " + name);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * Test-classpath jars a platform needs at runtime: its API and transitive libraries. Excludes this project's
     * own jars, test frameworks and the APIs of the other platforms (names given as prefixes).
     */
    private static Path[] apiClosure(String... otherPlatformPrefixes) {
        String cp = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        return Arrays.stream(cp.split(java.io.File.pathSeparator))
            .map(Path::of)
            .filter(p -> {
                String name = p.getFileName().toString();
                return name.endsWith(".jar") && !name.startsWith("authme-") && !name.startsWith("AuthMe")
                    && !TEST_FRAMEWORK_JAR.matcher(name).find()
                    && Arrays.stream(otherPlatformPrefixes).noneMatch(name::startsWith);
            })
            .toArray(Path[]::new);
    }

    private static final java.util.regex.Pattern TEST_FRAMEWORK_JAR = java.util.regex.Pattern.compile(
        "^(junit|opentest4j|apiguardian|mockito|byte-buddy|objenesis|hamcrest|surefire|jsonassert)");

    @Test
    void universalJarExistsAndHasNoTestClasses() {
        Path jar = prop("universal.jar");
        assertTrue(Files.isRegularFile(jar), "universal jar missing: " + jar);
        Map<String, byte[]> entries = readEntries(jar);
        List<String> testEntries = entries.keySet().stream()
            .filter(name -> TEST_CLASS.matcher(name).find())
            .toList();
        assertTrue(testEntries.isEmpty(), "test classes or test frameworks inside jar: " + testEntries);
    }

    @Test
    void descriptorsAreValidAndPointAtOwnPlatformEntrypoints() {
        Map<String, byte[]> entries = readEntries(prop("universal.jar"));

        String plugin = stringOf(entries, "plugin.yml");
        Matcher spigot = MAIN_LINE.matcher(plugin);
        assertTrue(spigot.find(), "plugin.yml has no main");
        assertEquals(SPIGOT_MAIN, spigot.group(1));

        String bungee = stringOf(entries, "bungee.yml");
        Matcher bungeeMain = MAIN_LINE.matcher(bungee);
        assertTrue(bungeeMain.find(), "bungee.yml has no main");
        assertEquals(BUNGEE_MAIN, bungeeMain.group(1));

        String velocity = stringOf(entries, "velocity-plugin.json").strip();
        assertTrue(velocity.startsWith("{") && velocity.endsWith("}"), "velocity-plugin.json is not a JSON object");
        Matcher velocityMain = JSON_MAIN.matcher(velocity);
        assertTrue(velocityMain.find(), "velocity-plugin.json has no main");
        assertEquals(VELOCITY_MAIN, velocityMain.group(1));
        Matcher id = JSON_ID.matcher(velocity);
        assertTrue(id.find() && !id.group(1).isBlank(), "velocity-plugin.json has no id");

        for (String descriptor : List.of(plugin, bungee, velocity)) {
            assertFalse(descriptor.contains("${"), "unresolved Maven placeholder in a descriptor");
        }
        for (String mainClass : List.of(SPIGOT_MAIN, BUNGEE_MAIN, VELOCITY_MAIN)) {
            assertTrue(entries.containsKey(mainClass.replace('.', '/') + ".class"), "main class missing: " + mainClass);
        }
    }

    @Test
    void classFileVersionsMatchEachPlatform() {
        int coreMax = intProp("universal.core.max.major");
        int spigotBaseMax = intProp("universal.spigot.base.major");
        int spigotMax = intProp("universal.spigot.max.major");
        int bungeeMax = intProp("universal.bungee.max.major");
        int velocityMax = intProp("universal.velocity.max.major");
        Map<String, byte[]> entries = readEntries(prop("universal.jar"));
        Set<String> shared = coreClassNames();
        List<String> violations = new ArrayList<>();
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            String name = entry.getKey();
            if (!name.endsWith(".class") || !name.startsWith(CORE_PKG)) {
                continue; // third-party libraries keep their own targets
            }
            int major = classMajor(entry.getValue());
            if (name.startsWith(BUNGEE_PKG)) {
                check(violations, name, major, bungeeMax);
            } else if (name.startsWith(VELOCITY_PKG)) {
                check(violations, name, major, velocityMax);
            } else if (name.startsWith(LIBS_PKG)) {
                // relocated Spigot libraries: their own targets, not AuthMe code
            } else if (SPIGOT_JAVA21.matcher(name).matches()) {
                check(violations, name, major, spigotMax);
            } else if (shared.contains(name)) {
                check(violations, name, major, coreMax);
            } else {
                check(violations, name, major, spigotBaseMax);
            }
        }
        assertTrue(violations.isEmpty(), "class file version violations: " + violations);
    }

    /**
     * Core classes: AuthMe classes of the universal jar that are not in the Spigot input and not platform or
     * relocated-library classes. Core is shaded once, so it appears in no platform input.
     */
    private static Set<String> coreClassNames() {
        Set<String> spigotClasses = readEntries(prop("universal.spigot.jar")).keySet();
        return readEntries(prop("universal.jar")).keySet().stream()
            .filter(name -> name.endsWith(".class") && name.startsWith(CORE_PKG)
                && !name.startsWith(BUNGEE_PKG) && !name.startsWith(VELOCITY_PKG) && !name.startsWith(LIBS_PKG)
                && !spigotClasses.contains(name))
            .collect(Collectors.toSet());
    }

    private static void check(List<String> violations, String name, int major, int max) {
        if (major > max) {
            violations.add(name + " major=" + major + " max=" + max);
        }
    }

    @Test
    void inputsHaveNoConflictingDuplicatesAndNothingIsLost() {
        Map<String, Path> inputs = new LinkedHashMap<>();
        inputs.put("spigot", prop("universal.spigot.jar"));
        inputs.put("bungee", prop("universal.bungee.jar"));
        inputs.put("velocity", prop("universal.velocity.jar"));

        Map<String, Map<String, byte[]>> perInput = new LinkedHashMap<>();
        Map<String, List<String>> owners = new TreeMap<>();
        for (Map.Entry<String, Path> input : inputs.entrySet()) {
            Map<String, byte[]> entries = readEntries(input.getValue());
            perInput.put(input.getKey(), entries);
            for (String name : entries.keySet()) {
                owners.computeIfAbsent(name, k -> new ArrayList<>()).add(input.getKey());
            }
        }

        List<String> conflicts = new ArrayList<>();
        for (Map.Entry<String, List<String>> owner : owners.entrySet()) {
            String name = owner.getKey();
            if (owner.getValue().size() < 2) {
                continue;
            }
            Set<String> hashes = owner.getValue().stream()
                .map(input -> sha256(perInput.get(input).get(name)))
                .collect(Collectors.toSet());
            if (hashes.size() > 1 && !isMergedResource(name)) {
                conflicts.add(name + " in " + owner.getValue());
            }
        }
        assertTrue(conflicts.isEmpty(), "conflicting duplicates across platform inputs: " + conflicts);

        Map<String, byte[]> universal = readEntries(prop("universal.jar"));
        List<String> lost = new ArrayList<>();
        for (String name : owners.keySet()) {
            if (!universal.containsKey(name) && !name.equals("META-INF/MANIFEST.MF")
                && !name.endsWith("module-info.class")) {
                lost.add(name);
            }
        }
        assertTrue(lost.isEmpty(), "entries lost while shading: " + lost);
    }

    private static boolean isMergedResource(String name) {
        return name.equals("META-INF/MANIFEST.MF") || name.endsWith("module-info.class")
            || name.startsWith("META-INF/services/") || name.startsWith("META-INF/maven/")
            || name.equals("LICENSE") || name.equals("NOTICE") || name.equals("META-INF/LICENSE")
            || name.equals("META-INF/NOTICE") || name.startsWith("META-INF/NOTICE")
            || name.startsWith("META-INF/LICENSE");
    }

    @Test
    void multiReleaseMetadataIsPreserved() throws IOException {
        Path jar = prop("universal.jar");
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry manifest = zip.getEntry("META-INF/MANIFEST.MF");
            assertNotNull(manifest, "manifest missing");
            String text = new String(zip.getInputStream(manifest).readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(text.contains("Multi-Release: true"), "Multi-Release header lost");
        }
    }

    /** Mirrors the relocation set of the universal shade: relocated libraries and unrelocated drivers/mail. */
    @Test
    void sharedLibrariesArePresentRelocatedOrDriverNamed() throws IOException {
        Map<String, byte[]> entries = readEntries(prop("universal.jar"));
        List<String> required = List.of(
            LIBS_PKG + "ch/jalu/configme/SettingsManager.class",
            LIBS_PKG + "ch/jalu/injector/Injector.class",
            LIBS_PKG + "ch/jalu/datasourcecolumns/Column.class",
            LIBS_PKG + "com/zaxxer/hikari/HikariDataSource.class",
            LIBS_PKG + "org/slf4j/LoggerFactory.class",
            LIBS_PKG + "org/bouncycastle/crypto/generators/Argon2BytesGenerator.class",
            LIBS_PKG + "com/maxmind/geoip2/DatabaseReader.class",
            LIBS_PKG + "com/warrenstrange/googleauth/GoogleAuthenticator.class",
            LIBS_PKG + "org/bstats/bukkit/Metrics.class",
            LIBS_PKG + "net/ricecode/similarity/SimilarityStrategy.class",
            LIBS_PKG + "com/google/common/base/Preconditions.class",
            "org/sqlite/JDBC.class",
            "com/mysql/cj/jdbc/Driver.class",
            "org/mariadb/jdbc/Driver.class",
            "org/postgresql/Driver.class",
            "org/apache/commons/mail/Email.class",
            "javax/mail/Session.class");
        List<String> missing = required.stream().filter(name -> !entries.containsKey(name)).toList();
        assertTrue(missing.isEmpty(), "universal jar lacks required libraries: " + missing);
        // Unrelocated originals must not be left behind for the relocated packages.
        assertFalse(entries.containsKey("ch/jalu/configme/SettingsManager.class"), "configme not relocated");
    }

    @Test
    void eachPlatformLoadsOnlyWithItsOwnApi() throws Exception {
        Path jar = prop("universal.jar");

        // Each platform main class must load with its own API alone (no foreign API, no parent classes).
        // Each loader gets its platform's API closure from the test classpath (API plus transitive libraries
        // such as bungeecord-chat, adventure, PacketEvents, Netty), minus every other platform's API.
        // Spigot (legacy) loader: spigot-api only, no Paper. Paper loader: spigot-api plus paper-api, for the 1.20.5+ set.
        try (URLClassLoader spigot = isolated(jar, apiClosure("velocity-", "bungeecord-api-", "paper-api-",
                 "packetevents-bungeecord-", "packetevents-velocity-"));
             URLClassLoader paper = isolated(jar, apiClosure("velocity-", "bungeecord-api-",
                 "packetevents-bungeecord-", "packetevents-velocity-"));
             URLClassLoader bungee = isolated(jar, apiClosure("spigot-api-", "paper-api-", "velocity-",
                 "packetevents-spigot-", "packetevents-velocity-"));
             URLClassLoader velocity = isolated(jar, apiClosure("spigot-api-", "paper-api-", "bungeecord-",
                 "packetevents-spigot-", "packetevents-bungeecord-"))) {
            assertEquals(SPIGOT_MAIN, Class.forName(SPIGOT_MAIN, false, spigot).getName());
            assertEquals(BUNGEE_MAIN, Class.forName(BUNGEE_MAIN, false, bungee).getName());
            assertEquals(VELOCITY_MAIN, Class.forName(VELOCITY_MAIN, false, velocity).getName());

            // Bungee and Velocity code must not bind to the Spigot API, and vice versa.
            assertLoadFails(spigot, BUNGEE_MAIN, "bungee main on spigot classpath");
            assertLoadFails(spigot, VELOCITY_MAIN, "velocity main on spigot classpath");
            assertLoadFails(bungee, SPIGOT_MAIN, "spigot main on bungee classpath");
            assertLoadFails(velocity, SPIGOT_MAIN, "spigot main on velocity classpath");

            // Core is Bukkit-dependent by design (AuthMe, events, columns): proxies only need their own packages to
            // load and link against their own API, plus the core classes those packages reference.
            Map<String, byte[]> bungeeInput = readEntries(prop("universal.bungee.jar"));
            Map<String, byte[]> velocityInput = readEntries(prop("universal.velocity.jar"));
            Map<String, byte[]> spigotInput = readEntries(prop("universal.spigot.jar"));

            List<String> bungeeOwn = failingClasses(bungee, classesUnder(bungeeInput, BUNGEE_PKG));
            assertTrue(bungeeOwn.isEmpty(), "bungee classes not loadable with Bungee API only: " + bungeeOwn);
            List<String> velocityOwn = failingClasses(velocity, classesUnder(velocityInput, VELOCITY_PKG));
            assertTrue(velocityOwn.isEmpty(), "velocity classes not loadable with Velocity API only: " + velocityOwn);

            // Legacy Spigot set (base bytecode, core) must link against spigot-api 1.16.5 alone.
            List<String> spigotCore = classesUnder(spigotInput, CORE_PKG).stream()
                .filter(name -> !name.startsWith(LIBS_PKG) && !SPIGOT_JAVA21.matcher(name).matches())
                .toList();
            List<String> spigotOwn = failingClasses(spigot, spigotCore);
            assertTrue(spigotOwn.isEmpty(), "spigot classes not loadable with Spigot API only: " + spigotOwn);

            // Java 21 / Paper / Folia adapters link only against paper-api, so they are checked on the Paper loader.
            List<String> paperSet = classesUnder(spigotInput, CORE_PKG).stream()
                // SpigotDialogHelper binds to the modern Spigot dialog API (net.md_5.bungee.api.dialog), not to paper-api.
                .filter(name -> SPIGOT_JAVA21.matcher(name).matches() && !name.contains("/SpigotDialogHelper"))
                .toList();
            assertFalse(paperSet.isEmpty(), "no Java 21 / Paper adapter classes found in the Spigot input");
            List<String> paperOwn = failingClasses(paper, paperSet);
            assertTrue(paperOwn.isEmpty(), "Paper/Java 21 classes not loadable with Paper API: " + paperOwn);
        }
    }

    private static List<String> classesUnder(Map<String, byte[]> entries, String prefix) {
        return entries.keySet().stream()
            .filter(name -> name.endsWith(".class") && name.startsWith(prefix))
            .toList();
    }

    private static URLClassLoader isolated(Path jar, Path... apis) throws IOException {
        // Parent null: only the JDK bootstrap, so the application classpath cannot leak in.
        URL[] urls = new URL[apis.length + 1];
        urls[0] = jar.toUri().toURL();
        for (int i = 0; i < apis.length; i++) {
            urls[i + 1] = apis[i].toUri().toURL();
        }
        return new URLClassLoader(urls, null);
    }

    /**
     * Passes when the class cannot be used on this loader: either it cannot load (missing superclass)
     * or its member signatures cannot be resolved (missing API types in method or field descriptors).
     */
    private static void assertLoadFails(ClassLoader loader, String name, String message) {
        try {
            Class<?> type = Class.forName(name, false, loader);
            type.getDeclaredMethods();
            type.getDeclaredFields();
        } catch (ClassNotFoundException | LinkageError expected) {
            return;
        }
        fail("expected load failure: " + message);
    }

    /**
     * Returns the given class entries that fail to load or link on the given loader. Loading does not initialize;
     * reflecting declared members forces linking of the signatures, so missing API types are caught.
     */
    private static List<String> failingClasses(ClassLoader loader, List<String> classEntries) {
        List<String> failures = new ArrayList<>();
        for (String name : classEntries) {
            String className = name.substring(0, name.length() - ".class".length()).replace('/', '.');
            try {
                Class<?> type = Class.forName(className, false, loader);
                type.getDeclaredMethods();
                type.getDeclaredFields();
            } catch (ClassNotFoundException | LinkageError e) {
                failures.add(className + " (" + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
            }
        }
        return failures;
    }

    @Test
    void reportsJarSizeAndComposition() throws IOException {
        Path jar = prop("universal.jar");
        long bytes = Files.size(jar);
        Map<String, byte[]> entries = readEntries(jar);
        long bungeeBytes = 0;
        long velocityBytes = 0;
        long spigotBytes = 0;
        long coreBytes = 0;
        long libsBytes = 0;
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            long size = entry.getValue().length;
            String name = entry.getKey();
            if (name.startsWith(BUNGEE_PKG)) {
                bungeeBytes += size;
            } else if (name.startsWith(VELOCITY_PKG)) {
                velocityBytes += size;
            } else if (name.startsWith(LIBS_PKG)) {
                libsBytes += size;
            } else if (name.startsWith(CORE_PKG)) {
                coreBytes += size;
            } else if (!name.startsWith("META-INF/")) {
                spigotBytes += size;
            }
        }
        String report = String.format(
            "universal jar: %d bytes (%.2f MiB), entries=%d%n"
                + "  authme core (uncompressed class+resource bytes): %d%n"
                + "  bungee package: %d%n  velocity package: %d%n  relocated libs fr/xephi/authme/libs: %d%n"
                + "  other (spigot resources/libs, descriptors): %d%n",
            bytes, bytes / (1024.0 * 1024.0), entries.size(), coreBytes, bungeeBytes, velocityBytes, libsBytes, spigotBytes);
        System.out.println(report);
        Files.writeString(prop("universal.jar").resolveSibling("universal-size-report.txt"), report);
        assertTrue(bytes > 0);
        // Dedup claim, measured against the standalone fat jars (Spigot, Bungee, Velocity each carry core and libraries).
        // The universal jar must cost little more than the Spigot fat jar and well under the three fat jars combined.
        long spigotStandalone = Files.size(prop("universal.spigot.standalone.jar"));
        long standaloneSum = spigotStandalone + Files.size(prop("universal.bungee.standalone.jar"))
            + Files.size(prop("universal.velocity.standalone.jar"));
        System.out.printf("universal/standalone-sum ratio: %.3f (universal %d, sum %d, spigot standalone %d)%n",
            bytes / (double) standaloneSum, bytes, standaloneSum, spigotStandalone);
        assertTrue(bytes <= spigotStandalone + 8L * 1024 * 1024,
            "universal jar " + bytes + " exceeds standalone Spigot " + spigotStandalone + " + 8 MiB");
        assertTrue(bytes < 0.75 * standaloneSum,
            "universal jar " + bytes + " is not under 0.75 of the standalone sum " + standaloneSum);
    }
}
