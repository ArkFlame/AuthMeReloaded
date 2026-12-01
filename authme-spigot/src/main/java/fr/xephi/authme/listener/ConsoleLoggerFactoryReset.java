package fr.xephi.authme.listener;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Clears the core logger factory's static cache on plugin shutdown so a disabled plugin and its class
 * loader are not retained. The factory lives in authme-core and exposes no public clear hook, and adding
 * one is outside this change's scope, so this module reaches the private static state reflectively once
 * per disable. Reflection is best-effort: a failure is logged and never aborts shutdown.
 *
 * <p>Releasing the shared writer and logger deliberately does NOT happen here. {@code PluginDisableEvent}
 * fires before {@code JavaPlugin.onDisable()}, and closing the writer here would discard the final
 * "disabled!" line. {@code AuthMe.onDisable()} calls the public {@code ConsoleLogger.clearReferences()}
 * in its finally block, after that line has been emitted.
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
            // The core may already have released the cache during a concurrent disable.
            if (loggers.get(null) instanceof Map<?, ?> cache) {
                cache.clear();
            }
            Field settings = factory.getDeclaredField("settings");
            settings.setAccessible(true);
            settings.set(null, null);
        } catch (ReflectiveOperationException | ClassCastException | SecurityException e) {
            LOGGER.log(Level.WARNING, "Could not clear AuthMe logger cache on shutdown; continuing", e);
        }
    }
}
