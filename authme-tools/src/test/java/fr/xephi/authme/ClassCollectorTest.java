package fr.xephi.authme;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.utils.ToolsConstants;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ClassCollector}.
 */
class ClassCollectorTest {

    @Test
    void collectsClassesFromAbsoluteRootIndependentOfWorkingDirectory(@TempDir Path tempDir) throws Exception {
        Path sourceRoot = tempDir.resolve("src").resolve("main").resolve("java");
        Path packageFolder = sourceRoot.resolve("tools").resolve("utils");
        Files.createDirectories(packageFolder);
        Path sourceFile = packageFolder.resolve("TagValueHolder.java");
        Files.copy(Paths.get(ToolsConstants.TOOLS_SOURCE_ROOT, "utils", "TagValueHolder.java"), sourceFile);

        ClassCollector collector = new ClassCollector(sourceRoot.toString(), "tools/utils");
        List<Class<?>> classes = collector.collectClasses();

        assertEquals(List.of(tools.utils.TagValueHolder.class), classes);
    }

    @Test
    void computesClassNameRelativeToRootWithNormalizedPaths(@TempDir Path tempDir) {
        String className = ClassCollector.resolveClassName(tempDir,
            tempDir.resolve("tools").resolve("..").resolve("tools").resolve("utils").resolve("Foo.java"));

        assertEquals("tools.utils.Foo", className);
    }

    @Test
    void failsClearlyWhenFileIsOutsideRoot(@TempDir Path tempDir) throws Exception {
        Path otherRoot = Files.createTempDirectory(tempDir, "other-");
        Path outsideFile = otherRoot.resolve("Outside.java");
        Files.write(outsideFile, new byte[0]);

        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> ClassCollector.resolveClassName(tempDir.resolve("source"), outsideFile));

        assertTrue(exception.getMessage().contains("is not inside the source root"), exception.getMessage());
    }

    @Test
    void toolsConstantsResolveExistingRepositoryFolders() {
        assertTrue(new File(ToolsConstants.MAIN_SOURCE_ROOT).isDirectory(),
            "Invalid main source root: " + ToolsConstants.MAIN_SOURCE_ROOT);
        assertTrue(new File(ToolsConstants.MAIN_RESOURCES_ROOT).isDirectory(),
            "Invalid resources root: " + ToolsConstants.MAIN_RESOURCES_ROOT);
        assertTrue(new File(ToolsConstants.TOOLS_TEST_SOURCE_ROOT).isDirectory(),
            "Invalid tools source root: " + ToolsConstants.TOOLS_TEST_SOURCE_ROOT);
    }
}
