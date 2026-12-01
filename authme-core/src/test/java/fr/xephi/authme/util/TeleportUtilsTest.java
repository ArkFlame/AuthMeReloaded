package fr.xephi.authme.util;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Tests for {@link TeleportUtils}. */
class TeleportUtilsTest {

    private Logger logger;

    @BeforeEach
    void setup() {
        logger = TestHelper.setupLogger();
        AtomicBoolean logged = ReflectionTestUtils.getFieldValue(
            TeleportUtils.class, null, "ASYNC_FALLBACK_LOGGED");
        logged.set(false);
    }

    @Test
    void shouldLogFirstAsyncFallbackOnlyOnce() {
        TeleportUtils.logAsyncFallback(new IllegalStateException("async API unavailable"));
        TeleportUtils.logAsyncFallback(new IllegalStateException("failed again"));

        verify(logger, times(1)).warning(startsWith("Async teleport failed"));
    }
}
