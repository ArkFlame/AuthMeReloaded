package tools.regression;

import fr.xephi.authme.message.MessageKey;
import org.bukkit.configuration.file.YamlConfiguration;
import tools.filegeneration.GeneratePluginYml;
import tools.messages.AddJavaDocToMessageEnumTask;
import tools.utils.TagReplacer;
import tools.utils.TagValue.NestedTagValue;
import tools.utils.TagValueHolder;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Dependency-free regression checks for the development tools. Run with
 * {@code mvn -o -q -pl authme-tools exec:java -Dexec.mainClass=tools.regression.ToolsRegressionChecks}.
 */
public final class ToolsRegressionChecks {
    private ToolsRegressionChecks() {
    }

    public static void main(String... args) throws Exception {
        templateValuesAreInsertedLiterally();
        pluginYmlTargetsAreDistinctAndExist();
        missingMessageDefinitionDoesNotThrow();
        System.out.println("Tools regression checks passed");
    }

    private static void templateValuesAreInsertedLiterally() {
        NestedTagValue items = new NestedTagValue();
        items.add(TagValueHolder.create().put("item", "cost $9 \\ ok"));
        String template = "[value]{value}[/value] [#items]{item}[/#items]";

        String result = TagReplacer.applyReplacements(template, TagValueHolder.create()
            .put("value", "$1\\path")
            .put("items", items));

        assertEquals("$1\\path cost $9 \\ ok", result.trim());
    }

    private static void pluginYmlTargetsAreDistinctAndExist() throws Exception {
        Field field = GeneratePluginYml.class.getDeclaredField("PLUGIN_YML_FILES");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<Path> paths = (List<Path>) field.get(null);
        assertEquals(3, paths.size());
        assertEquals(paths.size(), (int) paths.stream().distinct().count());
        for (Path path : paths) {
            assertTrue(Files.exists(path), "Missing plugin.yml: " + path);
        }
    }

    private static void missingMessageDefinitionDoesNotThrow() {
        assertEquals("", AddJavaDocToMessageEnumTask.getMessageForJavaDoc(
            new YamlConfiguration(), MessageKey.values()[0]));
    }

    private static void assertEquals(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected '" + expected + "' but got '" + actual + "'");
        }
    }

    private static void assertEquals(int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError("Expected " + expected + " but got " + actual);
        }
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
