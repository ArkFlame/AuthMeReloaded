package tools.messages;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.utils.FileIoUtils;

import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link MessageFileVerifier}.
 */
class MessageFileVerifierTest {

    @Test
    void reportsMalformedYamlInsteadOfMissingKeys(@TempDir Path tempDir) {
        File messagesFile = tempDir.resolve("messages_zz.yml").toFile();
        FileIoUtils.writeToFile(messagesFile.toPath(), "registration: [unclosed\n  username: x\n");

        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> new MessageFileVerifier(messagesFile));

        assertTrue(exception.getMessage().contains("parse"),
            "Expected a parse error, got: " + exception.getMessage());
        assertTrue(exception.getMessage().contains(messagesFile.getName()),
            "Expected the file name in the message, got: " + exception.getMessage());
    }
}
