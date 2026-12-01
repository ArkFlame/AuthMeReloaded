package fr.xephi.authme.initialization;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.TestHelper;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Gives every startup-related test a fresh logger and releases the shared logger afterwards.
 * Add with {@code @ExtendWith(StartupTestExtension.class)}.
 */
public class StartupTestExtension implements BeforeEachCallback, AfterEachCallback {

    @Override
    public void beforeEach(ExtensionContext context) {
        TestHelper.setupLogger();
    }

    @Override
    public void afterEach(ExtensionContext context) {
        ConsoleLogger.clearReferences();
    }
}
