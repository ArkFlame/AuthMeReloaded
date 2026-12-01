package fr.xephi.authme.settings;

import fr.xephi.authme.TestHelper;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Creates isolated, per-test config files from test resources. */
public final class TestConfigFiles {

    private TestConfigFiles() {
    }

    /**
     * Copies a resource from the test classpath into a test's temporary folder.
     *
     * @param resourcePath path understood by {@link TestHelper#getJarPath(String)}
     * @param folder the per-test temporary folder
     * @param fileName name of the file to create in the folder
     * @return the copied file
     */
    public static File copyFromJar(String resourcePath, File folder, String fileName) {
        File destination = new File(folder, fileName);
        try {
            Files.copy(TestHelper.getJarPath(resourcePath), destination.toPath());
        } catch (IOException e) {
            throw new IllegalStateException("Could not copy test file '" + resourcePath + "'", e);
        }
        return destination;
    }
}
