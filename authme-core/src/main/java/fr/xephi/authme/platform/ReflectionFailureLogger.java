package fr.xephi.authme.platform;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Reports a failing optional-API reflection probe once per probe name. Methods and fields that a
 * server version does not ship are expected, so these failures are debug-level and throttled to a
 * single message per site instead of one per call. Probe names come from fixed call sites, so the
 * set of logged names is bounded by the number of probes in the code base.
 */
public final class ReflectionFailureLogger {

    private static final Logger LOGGER = Logger.getLogger(ReflectionFailureLogger.class.getName());
    private static final Set<String> LOGGED_PROBES = ConcurrentHashMap.newKeySet();

    private ReflectionFailureLogger() {
    }

    /** Logs the first failure of {@code probe} only; later failures of the same probe stay silent. */
    public static void logOnce(String probe, Throwable cause) {
        if (LOGGED_PROBES.add(probe)) {
            LOGGER.log(Level.FINE, "Optional API probe '" + probe + "' failed; using fallback", cause);
        }
    }

    /**
     * Clears the throttling state so every probe logs once again. Idempotent and safe to call
     * on reload or disable, where a fresh set of probes must be able to report failures.
     */
    public static void reset() {
        LOGGED_PROBES.clear();
    }
}
