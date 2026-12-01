package fr.xephi.authme.platform;

import fr.xephi.authme.util.Utils;

/**
 * Entry point for obtaining a {@link SchedulerProvider}. The provider matching the
 * running server is detected at runtime: Folia servers get the region-aware
 * implementation, all other servers get the plain Bukkit implementation.
 */
public final class SchedulerProviders {

    /** Folia class whose presence identifies a region-threaded server. */
    public static final String FOLIA_SCHEDULER_CLASS =
        "io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler";

    private static final boolean FOLIA = isFolia();

    private SchedulerProviders() {
    }

    /**
     * @return a provider for the server this plugin is running on. A fresh instance is returned so each
     *         caller owns the scheduler handles it resolves.
     */
    public static SchedulerProvider current() {
        return FOLIA ? folia() : bukkit();
    }

    /** @return true if the Folia scheduler API is available on this server */
    public static boolean isFolia() {
        try {
            return Utils.isClassLoaded(FOLIA_SCHEDULER_CLASS);
        } catch (LinkageError e) {
            // The class is present but unusable on this runtime (e.g. compiled for a newer JDK).
            // Such a server cannot be Folia, so fall back to the Bukkit scheduler.
            return false;
        }
    }

    /** @return a provider backed by the Bukkit scheduler */
    public static SchedulerProvider bukkit() {
        return new BukkitSchedulerProvider();
    }

    /** @return a provider backed by Folia's region and async schedulers */
    public static SchedulerProvider folia() {
        return new FoliaSchedulerProvider();
    }
}
