package tools.helptranslation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.utils.FileIoUtils;

import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link HelpTranslationVerifier}.
 */
class HelpTranslationVerifierTest {

    @Test
    void reportsMalformedYamlInsteadOfMissingKeys(@TempDir Path tempDir) {
        File helpFile = tempDir.resolve("help_zz.yml").toFile();
        FileIoUtils.writeToFile(helpFile.toPath(), "commands: [unclosed\n  authme: x\n");

        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> new HelpTranslationVerifier(helpFile));

        assertTrue(exception.getMessage().contains("parse"),
            "Expected a parse error, got: " + exception.getMessage());
        assertTrue(exception.getMessage().contains(helpFile.getName()),
            "Expected the file name in the message, got: " + exception.getMessage());
    }
}
