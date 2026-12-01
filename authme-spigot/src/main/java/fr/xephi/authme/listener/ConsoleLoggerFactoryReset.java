package fr.xephi.authme.listener;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Drops the static logger cache and settings on plugin shutdown so a disabled plugin and its class
 * loader are not retained. The factory lives in authme-core and has no public clear API, so the
 * reset is owned by this module and reaches the factory state reflectively, once per disable.
 */
final class ConsoleLoggerFactoryReset {

    private static final Logger LOGGER = Logger.getLogger(ConsoleLoggerFactoryReset.class.getName());

    private ConsoleLoggerFactoryReset() {
    }

    /** Idempotent: clearing an already empty cache and null settings is a no-op. */
    static void reset() {
        try {
            Class<?> factory = Class.forName("fr.xephi.authme.output.ConsoleLoggerFactory");
            Field loggers = factory.getDeclaredField("consoleLoggers");
            loggers.setAccessible(true);
            ((Map<?, ?>) loggers.get(null)).clear();
            Field settings = factory.getDeclaredField("settings");
            settings.setAccessible(true);
            settings.set(null, null);
        } catch (ReflectiveOperationException | ClassCastException e) {
            LOGGER.log(Level.WARNING, "Could not clear AuthMe logger cache on shutdown", e);
        }
        clearConsoleLoggerReferences();
    }

    /** Closes and releases the shared log writer when the core version provides that hook. */
    private static void clearConsoleLoggerReferences() {
        try {
            Class.forName("fr.xephi.authme.ConsoleLogger").getMethod("clearReferences").invoke(null);
        } catch (ReflectiveOperationException e) {
            LOGGER.log(Level.FINE, "ConsoleLogger.clearReferences is not available in this core build", e);
        }
    }
}
