package tools.regression;

import fr.xephi.authme.message.MessageKey;
import org.bukkit.configuration.file.YamlConfiguration;
import tools.filegeneration.GeneratePluginYml;
import tools.messages.AddJavaDocToMessageEnumTask;
import tools.messages.VerifyMessagesTask;
import tools.utils.FileIoUtils;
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
        repeatedTagsKeepTheirOwnBody();
        languageCodesCannotEscapeTheMessagesFolder();
        fileIoUsesUtf8();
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

    private static void repeatedTagsKeepTheirOwnBody() {
        NestedTagValue rows = new NestedTagValue();
        rows.add(TagValueHolder.create().put("item", "X"));
        rows.add(TagValueHolder.create().put("item", "Y"));
        String template = "[opt]first[/opt] / [opt]second[/opt] / "
            + "[#items]{item}a[/#items]-[#items]{item}b[/#items]";

        String result = TagReplacer.applyReplacements(template, TagValueHolder.create()
            .put("opt", "unused").put("items", rows));

        assertEquals("first / second / Xa\nYa\n-Xb\nYb\n", result);
    }

    private static void languageCodesCannotEscapeTheMessagesFolder() {
        assertTrue(VerifyMessagesTask.isValidLanguageCode("en"), "Valid code must be accepted");
        assertTrue(VerifyMessagesTask.isValidLanguageCode("zhcn"), "Valid code must be accepted");
        assertFalse(VerifyMessagesTask.isValidLanguageCode("../../secret"));
        assertFalse(VerifyMessagesTask.isValidLanguageCode(".."));
        assertFalse(VerifyMessagesTask.isValidLanguageCode("messages_en.yml"));
        assertFalse(VerifyMessagesTask.isValidLanguageCode("en.yml"));
        assertFalse(VerifyMessagesTask.isValidLanguageCode(""));
        assertFalse(VerifyMessagesTask.isValidLanguageCode(null));
    }

    private static void fileIoUsesUtf8() throws Exception {
        Path folder = Files.createTempDirectory("authme-tools-regression-");
        Path file = folder.resolve("unicode.txt");
        try {
            FileIoUtils.writeToFile(file, "héllo €");
            assertEquals("héllo €", FileIoUtils.readFromFile(file));
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(folder);
        }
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

    private static void assertFalse(boolean condition) {
        if (condition) {
            throw new AssertionError("Expected false but got true");
        }
    }
}
