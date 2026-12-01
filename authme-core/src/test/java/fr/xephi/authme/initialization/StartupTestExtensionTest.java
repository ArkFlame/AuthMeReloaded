package fr.xephi.authme.initialization;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.ReflectionTestUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtensionContext;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

/** Regression check that the shared logger is installed and released around each test. */
class StartupTestExtensionTest {

    @Test
    void shouldInstallLoggerForEachTestAndClearItAfterwards() {
        StartupTestExtension extension = new StartupTestExtension();
        ExtensionContext context = mock(ExtensionContext.class);
        try {
            extension.beforeEach(context);
            assertNotNull(ReflectionTestUtils.getFieldValue(ConsoleLogger.class, null, "logger"));
        } finally {
            extension.afterEach(context);
        }
        assertNull(ReflectionTestUtils.getFieldValue(ConsoleLogger.class, null, "logger"));
    }
}
