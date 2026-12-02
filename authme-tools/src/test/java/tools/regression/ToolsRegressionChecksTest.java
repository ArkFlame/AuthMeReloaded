package tools.regression;

import fr.xephi.authme.message.MessageKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression checks for the development tools, run by Surefire.
 */
class ToolsRegressionChecksTest {

    @Test
    void templateValuesAreInsertedLiterally() {
        NestedTagValue items = new NestedTagValue();
        items.add(TagValueHolder.create().put("item", "cost $9 \\ ok"));
        String template = "[value]{value}[/value] [#items]{item}[/#items]";

        String result = TagReplacer.applyReplacements(template, TagValueHolder.create()
            .put("value", "$1\\path")
            .put("items", items));

        assertEquals("$1\\path cost $9 \\ ok", result.trim());
    }

    @Test
    void repeatedTagsKeepTheirOwnBody() {
        NestedTagValue rows = new NestedTagValue();
        rows.add(TagValueHolder.create().put("item", "X"));
        rows.add(TagValueHolder.create().put("item", "Y"));
        String template = "[opt]first[/opt] / [opt]second[/opt] / "
            + "[#items]{item}a[/#items]-[#items]{item}b[/#items]";

        String result = TagReplacer.applyReplacements(template, TagValueHolder.create()
            .put("opt", "unused").put("items", rows));

        assertEquals("first / second / Xa\nYa\n-Xb\nYb\n", result);
    }

    @Test
    void languageCodesCannotEscapeTheMessagesFolder() {
        assertTrue(VerifyMessagesTask.isValidLanguageCode("en"), "Valid code must be accepted");
        assertTrue(VerifyMessagesTask.isValidLanguageCode("zhcn"), "Valid code must be accepted");
        assertFalse(VerifyMessagesTask.isValidLanguageCode("../../secret"));
        assertFalse(VerifyMessagesTask.isValidLanguageCode(".."));
        assertFalse(VerifyMessagesTask.isValidLanguageCode("messages_en.yml"));
        assertFalse(VerifyMessagesTask.isValidLanguageCode("en.yml"));
        assertFalse(VerifyMessagesTask.isValidLanguageCode(""));
        assertFalse(VerifyMessagesTask.isValidLanguageCode(null));
    }

    @Test
    void fileIoUsesUtf8() throws Exception {
        Path folder = Files.createTempDirectory("authme-tools-regression-");
        Path file = folder.resolve("unicode.txt");
        try {
            FileIoUtils.writeToFile(file, "héllo €");
            assertEquals("héllo €", FileIoUtils.readFromFile(file));
            assertThrows(IllegalStateException.class,
                () -> FileIoUtils.readFromFile(folder.resolve("missing.txt")));
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(folder);
        }
    }

    @Test
    void pluginYmlTargetsAreDistinctAndExist() throws Exception {
        Field field = GeneratePluginYml.class.getDeclaredField("PLUGIN_YML_FILES");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<Path> paths = (List<Path>) field.get(null);
        assertEquals(2, paths.size());
        assertEquals(paths.size(), (int) paths.stream().distinct().count());
        for (Path path : paths) {
            assertTrue(Files.exists(path), "Missing plugin.yml: " + path);
        }
    }

    @Test
    void missingMessageDefinitionDoesNotThrow() {
        assertEquals("", AddJavaDocToMessageEnumTask.getMessageForJavaDoc(
            new YamlConfiguration(), MessageKey.values()[0]));
    }
}
