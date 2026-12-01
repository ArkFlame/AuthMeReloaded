package fr.xephi.authme.proxy;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Function;

/**
 * Shared fixture for the premium-name proxy family. Owns the recording logger so each test only has to
 * decide which normalizer it needs; instances are isolated per fixture.
 */
final class PremiumNamesFixture {

    private static final Function<String, String> LOWER_CASE = name -> name.toLowerCase(Locale.ROOT);

    private final RecordingLogger logger = new RecordingLogger();

    PremiumNames newNames() {
        return new PremiumNames(null, logger, null, LOWER_CASE);
    }

    PremiumNames newNames(Function<String, String> normalizer) {
        return new PremiumNames(null, logger, null, normalizer);
    }

    PremiumNames newNames(Path dataDirectory, ScheduledExecutorService executor) {
        return new PremiumNames(dataDirectory, logger, executor, LOWER_CASE);
    }

    List<String> warnings() {
        return logger.warnings;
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
