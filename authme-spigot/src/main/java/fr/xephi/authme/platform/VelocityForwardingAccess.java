package fr.xephi.authme.platform;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Resolves Paper's Velocity forwarding configuration once and reuses the reflective handles
 * on every subsequent check. A missing or unreadable configuration degrades to "disabled"
 * and is reported exactly once instead of logging on every login.
 */
public final class VelocityForwardingAccess {

    private static final String CONFIG_CLASS = "io.papermc.paper.configuration.GlobalConfiguration";
    private static final Logger LOGGER = Logger.getLogger(VelocityForwardingAccess.class.getName());

    private static final VelocityForwardingAccess INSTANCE = new VelocityForwardingAccess(
        VelocityForwardingAccess.class.getClassLoader(), CONFIG_CLASS);

    private final ClassLoader loader;
    private final String className;
    private volatile Handles handles;
    private volatile boolean failureReported;

    VelocityForwardingAccess(ClassLoader loader) {
        this(loader, CONFIG_CLASS);
    }

    VelocityForwardingAccess(ClassLoader loader, String className) {
        this.loader = loader;
        this.className = className;
    }

    /** Checks the running server's Velocity forwarding flag, resolving the handles only once. */
    static boolean isEnabled() {
        return INSTANCE.check();
    }

    /** Forgets the probe so a plugin reload resolves the possibly swapped configuration again. */
    public static void reset() {
        INSTANCE.resetCachedHandles();
    }

    /**
     * Reads the current flag through cached handles. A failed probe is not cached: the next check
     * retries, so a configuration that becomes readable after startup is picked up. The failure is
     * still reported only once per probe streak to keep the log quiet.
     */
    boolean check() {
        Handles current = handles;
        if (current == null) {
            synchronized (this) {
                current = handles;
                if (current == null) {
                    current = resolve();
                    if (current.failure != null) {
                        reportFailureOnce(current.failure);
                        return false;
                    }
                    handles = current;
                }
            }
        }
        return current.read();
    }

    void resetCachedHandles() {
        synchronized (this) {
            handles = null;
            failureReported = false;
        }
    }

    private void reportFailureOnce(Throwable failure) {
        if (!failureReported) {
            failureReported = true;
            LOGGER.log(Level.WARNING, "Could not read Paper Velocity forwarding settings; "
                + "assuming proxy forwarding is disabled", failure);
        }
    }

    /** Resolves the class, its singleton and the fields forming the forwarding flag once. */
    Handles resolve() {
        try {
            Class<?> configClass = Class.forName(className, false, loader);
            Method get = configClass.getMethod("get");
            Object config = get.invoke(null);
            Field proxies = configClass.getField("proxies");
            Object proxiesValue = proxies.get(config);
            Field velocity = proxiesValue.getClass().getField("velocity");
            Object velocityValue = velocity.get(proxiesValue);
            Field enabled = velocityValue.getClass().getField("enabled");
            return new Handles(config, proxies, velocity, enabled, null);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return new Handles(null, null, null, null, e);
        }
    }

    /** Cached reflective path to the forwarding flag; a failed probe is a reusable no-op. */
    static final class Handles {
        private final Object config;
        private final Field proxies;
        private final Field velocity;
        private final Field enabled;
        private final Throwable failure;

        Handles(Object config, Field proxies, Field velocity, Field enabled, Throwable failure) {
            this.config = config;
            this.proxies = proxies;
            this.velocity = velocity;
            this.enabled = enabled;
            this.failure = failure;
        }

        boolean read() {
            if (failure != null) {
                return false;
            }
            try {
                Object proxiesValue = proxies.get(config);
                Object velocityValue = velocity.get(proxiesValue);
                return Boolean.TRUE.equals(enabled.get(velocityValue));
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.log(Level.FINE, "Cached Velocity forwarding handle could not be read", e);
                return false;
            }
        }
    }
}
