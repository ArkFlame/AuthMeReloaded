package tools.messages;

import fr.xephi.authme.message.MessageKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CheckMessageKeyUsages}.
 */
class CheckMessageKeyUsagesTest {

    @Test
    void doesNotCountPrefixKeysAsUsage() {
        String source = "MessageKey.SECONDS;";

        assertFalse(CheckMessageKeyUsages.isUsedInSource(source, MessageKey.SECOND));
        assertTrue(CheckMessageKeyUsages.isUsedInSource(source, MessageKey.SECONDS));
    }

    @Test
    void reportsPrefixKeyAsUnused(@TempDir Path tempDir) throws Exception {
        Path sourceFile = tempDir.resolve("Usage.java");
        Files.write(sourceFile, "class Usage { Object key = MessageKey.SECONDS; }".getBytes());

        List<MessageKey> unusedKeys = CheckMessageKeyUsages.findUnusedKeys(tempDir.toFile());

        assertTrue(unusedKeys.contains(MessageKey.SECOND), "SECOND must be reported as unused");
        assertFalse(unusedKeys.contains(MessageKey.SECONDS), "SECONDS is used and must not be reported");
    }
}
