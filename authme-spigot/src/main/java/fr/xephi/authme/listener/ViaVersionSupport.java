package fr.xephi.authme.listener;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Resolves ViaVersion's reflection handles once and reuses them for every client protocol check.
 * A missing or unreadable ViaVersion API degrades to "unknown" so a join is never blocked by it.
 */
final class ViaVersionSupport {

    private static final String VIA_PLUGIN_NAME = "ViaVersion";
    private static final String VIA_API_CLASS = "com.viaversion.viaversion.api.ViaAPI";
    private static final String VIA_CLASS = "com.viaversion.viaversion.api.Via";

    private static volatile Accessor accessor;
    // Plugin presence is stable once seen; cache it so the plugin lookup is not repeated per connection.
    // Absence is deliberately not cached: ViaVersion may still be starting when AuthMe begins probing.
    private static volatile boolean viaVersionPresent;

    private ViaVersionSupport() {
    }

    /** Returns the client's protocol version, or {@code -1} when it cannot be determined. */
    static int getProtocolVersion(UUID playerId) {
        try {
            if (!viaVersionPresent) {
                if (Bukkit.getPluginManager().getPlugin(VIA_PLUGIN_NAME) == null) {
                    return -1;
                }
                // Benign race: concurrent probes may both see false and set true; both saw the plugin.
                viaVersionPresent = true;
            }
            Accessor current = accessor;
            if (current == null) {
                current = resolve();
                // Do not cache a failed probe: ViaVersion may still be initialising when AuthMe starts.
                if (current.getApi != null) {
                    accessor = current;
                }
            }
            if (current.getApi == null) {
                return -1;
            }
            Object api = current.getApi.invoke(null);
            if (api == null) {
                // ViaVersion reported no API: treat it as unavailable and rediscover on a later probe.
                reset();
                return -1;
            }
            return (int) current.getPlayerVersion.invoke(api, playerId);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // A failing cached accessor means ViaVersion was unloaded or reloaded and its Method
            // handles belong to a stale classloader. Clearing presence forces the next probe to
            // re-check Bukkit; clearing the accessor forces a fresh resolve against the new loader.
            reset();
            return -1;
        }
    }

    /** Drops all cached ViaVersion state; called on plugin shutdown/reload and on accessor failure. */
    static void reset() {
        viaVersionPresent = false;
        accessor = null;
    }

    private static Accessor resolve() {
        try {
            Class<?> viaApi = Class.forName(VIA_API_CLASS);
            Method getApi = Class.forName(VIA_CLASS).getMethod("getAPI");
            Method getPlayerVersion = viaApi.getMethod("getPlayerVersion", UUID.class);
            return new Accessor(getApi, getPlayerVersion);
        } catch (ReflectiveOperationException | LinkageError e) {
            return new Accessor(null, null);
        }
    }

    private static final class Accessor {
        private final Method getApi;
        private final Method getPlayerVersion;

        private Accessor(Method getApi, Method getPlayerVersion) {
            this.getApi = getApi;
            this.getPlayerVersion = getPlayerVersion;
        }
    }
}
