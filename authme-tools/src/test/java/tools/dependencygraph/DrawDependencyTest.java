package tools.dependencygraph;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link DrawDependency}.
 */
class DrawDependencyTest {

    private static class FirstSource {
        static class Node {
        }
    }

    private static class SecondSource {
        static class Node {
        }
    }

    @Test
    void writesGraphIntoSelectedDirectory(@TempDir Path tempDir) throws IOException {
        DrawDependency drawDependency = new DrawDependency(tempDir);
        drawDependency.addDependency(FirstSource.Node.class, SecondSource.Node.class);

        drawDependency.writeDotFile();

        Path dotFile = tempDir.resolve("graph.dot");
        assertTrue(Files.exists(dotFile), "Expected graph.dot in " + tempDir);
        String content = new String(Files.readAllBytes(dotFile));
        assertTrue(content.contains("\"" + FirstSource.Node.class.getName() + "\" -> \""
            + SecondSource.Node.class.getName() + "\""), content);
    }

    @Test
    void sameSimpleNameClassesInDifferentPackagesDoNotCollapse() throws IOException {
        Path outputDir = Files.createTempDirectory("authme-draw-dependency-");
        try {
            DrawDependency drawDependency = new DrawDependency(outputDir);
            drawDependency.addDependency(FirstSource.Node.class, SecondSource.Node.class);
            drawDependency.addDependency(SecondSource.Node.class, FirstSource.Node.class);

            drawDependency.writeDotFile();

            String content = new String(Files.readAllBytes(outputDir.resolve("graph.dot")));
            assertTrue(content.contains(FirstSource.Node.class.getName()));
            assertTrue(content.contains(SecondSource.Node.class.getName()));
            assertEquals(0, countOccurrences(content, "\"Node\""), "Simple names must not be used as node ids");
        } finally {
            Files.deleteIfExists(outputDir.resolve("graph.dot"));
            Files.deleteIfExists(outputDir);
        }
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        for (int index = text.indexOf(needle); index >= 0; index = text.indexOf(needle, index + needle.length())) {
            ++count;
        }
        return count;
    }
}
