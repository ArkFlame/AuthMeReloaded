package fr.xephi.authme.proxy;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Contract tests for chunked premium-list parsing and malformed/empty payload handling. */
class PremiumNamesTest {

    private static final Function<String, String> LOWER_CASE =
        name -> name.toLowerCase(Locale.ROOT);

    @Test
    void shouldReplaceNamesFromSingleChunk() {
        RecordingLogger logger = new RecordingLogger();
        PremiumNames names = new PremiumNames(null, logger, null, LOWER_CASE);

        names.handleChunk("0:1:Notch,Jeb_");

        assertTrue(names.contains("notch"));
        assertTrue(names.contains("jeb_"));
    }

    @Test
    void shouldBufferChunksUntilLastAndDiscardOutOfOrderOnes() {
        RecordingLogger logger = new RecordingLogger();
        PremiumNames names = new PremiumNames(null, logger, null, LOWER_CASE);

        names.handleChunk("broken");
        assertTrue(logger.warnings.size() >= 1, "malformed payload must be reported");
        assertFalse(names.contains("notch"));

        names.handleChunk("0:0:Notch");
        assertFalse(names.contains("notch"), "non-final chunk must not be applied yet");

        names.handleChunk("1:1:Jeb_");
        assertTrue(names.contains("notch"));
        assertTrue(names.contains("jeb_"));

        names.handleChunk("2:1:Herobrine");
        assertFalse(names.contains("herobrine"));
    }

    @Test
    void shouldIgnoreNamesThatNormalizeToEmpty() {
        RecordingLogger logger = new RecordingLogger();
        Function<String, String> droppingNormalizer = name -> "x".equals(name) ? "" : name;
        PremiumNames names = new PremiumNames(null, logger, null, droppingNormalizer);

        names.handleChunk("0:1:x,y");

        assertFalse(names.contains(""));
        assertTrue(names.contains("y"));
    }

    private static final class RecordingLogger implements PremiumNames.LoggerAdapter {
        private final List<String> warnings = new ArrayList<>();

        @Override
        public void info(String message) {
            // Not relevant to these assertions.
        }

        @Override
        public void warning(String message) {
            warnings.add(message);
        }
    }
}
