package fr.xephi.authme;

import ch.jalu.configme.properties.Property;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.settings.Settings;
import org.bukkit.entity.Player;
import org.mockito.Mockito;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/**
 * AuthMe test utilities.
 */
public final class TestHelper {

    public static final String SOURCES_FOLDER = "src/main/java/";
    public static final String TEST_SOURCES_FOLDER = "src/test/java/";
    public static final String TEST_RESOURCES_FOLDER = "src/test/resources/";
    public static final String PROJECT_ROOT = "/fr/xephi/authme/";

    private TestHelper() {
    }

    /**
     * Return a {@link File} to a file in the JAR's resources (main or test).
     *
     * @param path The absolute path to the file
     * @return The project file
     */
    public static File getJarFile(String path) {
        return new File(getUriOrThrow(path));
    }

    /**
     * Return a {@link Path} to a file in the JAR's resources (main or test).
     *
     * @param path The absolute path to the file
     * @return The Path object to the file
     */
    public static Path getJarPath(String path) {
        return Paths.get(getUriOrThrow(path));
    }

    private static URI getUriOrThrow(String path) {
        URL url = TestHelper.class.getResource(path);
        if (url == null) {
            throw new IllegalStateException("File '" + path + "' could not be loaded");
        }
        try {
            return url.toURI();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("File '" + path + "' cannot be converted to a URI", e);
        }
    }

    /**
     * Finds the repository root by walking up from the current working directory. Tests can therefore
     * read repository files regardless of whether Maven runs them from the module or from the root.
     *
     * @return the path to the repository root
     */
    public static Path findProjectRoot() {
        Path start = Paths.get("").toAbsolutePath();
        for (Path dir = start; dir != null; dir = dir.getParent()) {
            if (Files.isRegularFile(dir.resolve("authme-api/pom.xml"))) {
                return dir;
            }
        }
        throw new IllegalStateException("Could not find project root from " + start);
    }

    /**
     * Assign the necessary fields on ConsoleLogger with mocks.
     *
     * @return The logger mock used
     */
    public static Logger setupLogger() {
        Logger logger = Mockito.mock(Logger.class);
        ConsoleLogger.initialize(logger, null);
        return logger;
    }

    /**
     * Set ConsoleLogger to use a new real logger.
     *
     * @return The real logger used by ConsoleLogger
     */
    public static Logger setRealLogger() {
        Logger logger = Logger.getAnonymousLogger();
        ConsoleLogger.initialize(logger, null);
        return logger;
    }

    /**
     * Configures the player mock to return the given IP address.
     *
     * @param player the player mock
     * @param ip the ip address it should return
     */
    public static void mockIpAddressToPlayer(Player player, String ip) {
        try {
            InetAddress inetAddress = InetAddress.getByName(ip);
            InetSocketAddress inetSocketAddress = new InetSocketAddress(inetAddress, 8093);
            given(player.getAddress()).willReturn(inetSocketAddress);
        } catch (UnknownHostException e) {
            throw new IllegalStateException("Invalid IP address: " + ip, e);
        }
    }

    /**
     * Configures the Settings mock to return the property's default value for any given property.
     *
     * @param settings the settings mock
     */
    @SuppressWarnings("unchecked")
    public static void returnDefaultsForAllProperties(Settings settings) {
        given(settings.getProperty(any(Property.class)))
            .willAnswer(invocation -> ((Property<?>) invocation.getArgument(0)).getDefaultValue());
    }

    /**
     * Creates a file with the given name in the provided folder. Throws an exception if the file
     * could not be created.
     *
     * @param folder the folder to create the file in
     * @param filename the name of the file to create
     * @return the created file
     */
    public static File createFile(File folder, String filename) throws IOException {
        File file = new File(folder, filename);
        boolean created = file.createNewFile();
        if (!created) {
            throw new IllegalStateException("Could not create file '" + filename + "' in " + folder);
        }
        return file;
    }

    /**
     * Waits up to five seconds for the latch, restoring the interrupt flag on timeout or interruption.
     * Used by worker threads that must not wait forever for their test to release them.
     *
     * @param latch the latch to await
     */
    public static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                Thread.currentThread().interrupt();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Creates a player auth fixture with a fixed password hash.
     *
     * @param name the player name
     * @return the fixture
     */
    public static PlayerAuth auth(String name) {
        return PlayerAuth.builder()
            .name(name)
            .realName(name)
            .password(new HashedPassword("hash", "salt"))
            .build();
    }
}
