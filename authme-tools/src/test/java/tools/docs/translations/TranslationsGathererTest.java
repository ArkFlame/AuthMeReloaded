package tools.docs.translations;

import fr.xephi.authme.message.MessageKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.utils.FileIoUtils;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for {@link TranslationsGatherer}.
 */
class TranslationsGathererTest {

    @Test
    void doesNotCountEmptyValuesAsAvailableMessages(@TempDir Path tempDir) {
        File messagesFile = tempDir.resolve("messages_en.yml").toFile();
        FileIoUtils.writeToFile(messagesFile.toPath(),
            "time:\n  second: \"translated\"\n  seconds: \"\"\n");

        TranslationsGatherer gatherer = new TranslationsGatherer(tempDir.toFile());
        List<TranslationsGatherer.TranslationInfo> info = gatherer.getTranslationInfo();

        assertEquals(1, info.size());
        assertEquals("en", info.get(0).getCode());
        assertEquals(1.0 / MessageKey.values().length, info.get(0).getPercentTranslated(), 1e-9,
            "Only the non-empty SECOND translation may count");
    }
}
