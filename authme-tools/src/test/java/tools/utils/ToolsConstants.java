package tools.utils;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Constants for the src/tools folder.
 * <p>
 * The repository root is located by walking up from the working directory until a directory containing both
 * {@code authme-core} and {@code authme-tools} is found, so the tools work from the repository root as well as
 * from the authme-tools module. A different location can be forced with the {@code authme.tools.root} system
 * property; if no root is found the class fails with an explicit message instead of using bogus paths.
 */
public final class ToolsConstants {

    /** System property that overrides the detected repository root. */
    public static final String ROOT_OVERRIDE_PROPERTY = "authme.tools.root";

    private static final Path REPOSITORY_ROOT = resolveRepositoryRoot();

    private static final Path TOOLS_MODULE_ROOT = REPOSITORY_ROOT.resolve("authme-tools");

    public static final String MAIN_SOURCE_ROOT = asDirectory(REPOSITORY_ROOT.resolve("authme-core")
        .resolve("src").resolve("main").resolve("java"));

    public static final String REPOSITORY_ROOT_PATH = asDirectory(REPOSITORY_ROOT);

    public static final String MAIN_RESOURCES_ROOT = asDirectory(REPOSITORY_ROOT.resolve("authme-core")
        .resolve("src").resolve("main").resolve("resources"));

    public static final String CORE_TEST_SOURCE_ROOT = asDirectory(REPOSITORY_ROOT.resolve("authme-core")
        .resolve("src").resolve("test").resolve("java"));

    public static final String CORE_TEST_RESOURCES_ROOT = asDirectory(REPOSITORY_ROOT.resolve("authme-core")
        .resolve("src").resolve("test").resolve("resources"));

    public static final String TOOLS_TEST_SOURCE_ROOT = asDirectory(TOOLS_MODULE_ROOT.resolve("src")
        .resolve("test").resolve("java"));

    public static final String TOOLS_SOURCE_ROOT = asDirectory(TOOLS_MODULE_ROOT.resolve("src")
        .resolve("test").resolve("java").resolve("tools"));

    // Docs are published at the repository root, while the tools run from the authme-tools module.
    public static final String DOCS_FOLDER = asDirectory(REPOSITORY_ROOT.resolve("docs"));

    public static final String DOCS_FOLDER_URL = "https://github.com/AuthMe/AuthMeReloaded/tree/master/docs/";

    private ToolsConstants() {
    }

    private static Path resolveRepositoryRoot() {
        String override = System.getProperty(ROOT_OVERRIDE_PROPERTY);
        if (override != null && !override.trim().isEmpty()) {
            return validateRoot(Paths.get(override).toAbsolutePath().normalize(),
                "system property '" + ROOT_OVERRIDE_PROPERTY + "'");
        }
        Path current = Paths.get("").toAbsolutePath().normalize();
        for (Path candidate = current; candidate != null; candidate = candidate.getParent()) {
            if (isRepositoryRoot(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not locate the AuthMe repository root from working directory '"
            + current + "': no parent directory contains both 'authme-core' and 'authme-tools'. "
            + "Run the tools from the repository or set -D" + ROOT_OVERRIDE_PROPERTY + "=<path>.");
    }

    private static Path validateRoot(Path root, String source) {
        if (!isRepositoryRoot(root)) {
            throw new IllegalStateException("Invalid AuthMe repository root '" + root + "' from " + source
                + "': the directory must contain both 'authme-core' and 'authme-tools'.");
        }
        return root;
    }

    private static boolean isRepositoryRoot(Path directory) {
        return Files.isDirectory(directory.resolve("authme-core"))
            && Files.isDirectory(directory.resolve("authme-tools"));
    }

    private static String asDirectory(Path path) {
        return path.toString() + File.separator;
    }
}
