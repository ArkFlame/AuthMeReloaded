package tools.messages;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.utils.FileIoUtils;
import tools.utils.ToolsConstants;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Tests for {@link MessagesFileWriter}.
 */
class MessagesFileWriterTest {

    private static final String DEFAULT_MESSAGES_PATH = "messages/messages_en.yml";

    private static final File DEFAULT_MESSAGES_FILE =
        new File(ToolsConstants.MAIN_RESOURCES_ROOT, DEFAULT_MESSAGES_PATH);

    @Test
    void writesIdenticalFileOnConsecutiveRuns(@TempDir Path tempDir) throws Exception {
        Path messagesFile = tempDir.resolve("messages_zz.yml");
        Files.copy(DEFAULT_MESSAGES_FILE.toPath(), messagesFile);
        FileConfiguration defaultConfiguration = YamlConfiguration.loadConfiguration(DEFAULT_MESSAGES_FILE);

        MessagesFileWriter.writeToFileWithCommentsFromDefault(messagesFile.toFile(), defaultConfiguration);
        byte[] first = Files.readAllBytes(messagesFile);
        MessagesFileWriter.writeToFileWithCommentsFromDefault(messagesFile.toFile(), defaultConfiguration);
        byte[] second = Files.readAllBytes(messagesFile);

        assertEquals(new String(first), new String(second));
        String content = new String(second);
        assertFalse(content.contains("::COMMENT::"), "Comment marker leaked into the file");
        assertFalse(content.contains(": null"), "A missing value was written as null");
    }

    @Test
    void missingDefaultDoesNotWriteNullMarker(@TempDir Path tempDir) {
        File messagesFile = tempDir.resolve("messages_zz.yml").toFile();
        FileIoUtils.writeToFile(messagesFile.toPath(), "registration:\n  username: custom\n");
        FileConfiguration emptyDefault = new YamlConfiguration();

        MessagesFileWriter.writeToFileWithCommentsFromDefault(messagesFile, emptyDefault);

        String content = FileIoUtils.readFromFile(messagesFile.toPath());
        assertFalse(content.contains("::COMMENT::"), "Comment marker leaked into the file");
        assertFalse(content.contains("null"), "A missing default was written as null");
    }
}
