package fr.xephi.authme.platform;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.service.CancellableTask;
import io.papermc.paper.threadedregions.scheduler.EntityScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.PluginManager;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Region-safe dispatch for the work the shared {@link SchedulerProvider} does not cover:
 * region ownership checks and tasks bound to an entity's owning thread.
 *
 * <p>Global and asynchronous scheduling is handled by the core FoliaSchedulerProvider
 * through the platform adapter, so it is deliberately not duplicated here. Submitted entity
 * tasks are tracked so a plugin disable can cancel them, and no task is submitted once the
 * plugin has been disabled.</p>
 */
final class FoliaTaskScheduler {

    private static final CancellableTask NO_OP_TASK = () -> { };

    private static final String RETIRED_SUFFIX = " because the entity scheduler was retired";

    private static final Logger LOGGER = Logger.getLogger(FoliaTaskScheduler.class.getName());

    private final Set<CancellableTask> trackedTasks = ConcurrentHashMap.newKeySet();

    // Registers the disable listener on the global thread; entity tasks may run on an async login thread.
    private final SchedulerProvider scheduler;

    // Written and read on different threads: the owner pins the disable listener to one plugin instance.
    private volatile AuthMe lifecycleOwner;
    private volatile boolean shutdown;

    FoliaTaskScheduler(SchedulerProvider scheduler) {
        this.scheduler = scheduler;
    }

    static boolean isOwnedByCurrentThread(Entity entity) {
        return Bukkit.isOwnedByCurrentRegion(entity);
    }

    static boolean isOwnedByCurrentThread(Location location) {
        return Bukkit.isOwnedByCurrentRegion(location);
    }

    void runOnEntityThread(AuthMe plugin, Entity entity, Runnable task) {
        if (shutdown || isDisabled(plugin)) {
            shutdown();
            return;
        }
        ensureLifecycle(plugin);
        OneShotTask tracked = new OneShotTask(task);
        submitOneShot(entity.getScheduler(), plugin, tracked, "entity task", -1L);
    }

    CancellableTask runDelayedOnEntityThread(AuthMe plugin, Entity entity, Runnable task, long delay) {
        if (shutdown || isDisabled(plugin)) {
            shutdown();
            return NO_OP_TASK;
        }
        ensureLifecycle(plugin);
        OneShotTask tracked = new OneShotTask(task);
        submitOneShot(entity.getScheduler(), plugin, tracked, "delayed entity task", delay);
        return tracked;
    }

    CancellableTask runAtFixedRateOnEntityThread(AuthMe plugin, Entity entity, Runnable task,
                                                  long delay, long period) {
        if (shutdown || isDisabled(plugin)) {
            shutdown();
            return NO_OP_TASK;
        }
        ensureLifecycle(plugin);
        try {
            return track(
                entity.getScheduler().runAtFixedRate(plugin, ignored -> task.run(), null,
                    atLeastOneTick(delay), atLeastOneTick(period)),
                "repeating entity task");
        } catch (RuntimeException e) {
            LOGGER.log(Level.FINE, "Skipped repeating entity task because the scheduler rejected it", e);
            return NO_OP_TASK;
        }
    }

    /** Folia rejects delays and periods below one tick, whereas the Bukkit scheduler treats 0 as "next tick". */
    private static long atLeastOneTick(long ticks) {
        return Math.max(1L, ticks);
    }

    private static boolean isDisabled(AuthMe plugin) {
        return plugin != null && !plugin.isEnabled();
    }

    /** Registers one disable listener per plugin instance, so tracked tasks are released on reload too. */
    private void ensureLifecycle(AuthMe plugin) {
        if (plugin == null || plugin == lifecycleOwner) {
            return;
        }
        synchronized (this) {
            if (plugin != lifecycleOwner) {
                lifecycleOwner = plugin;
                Runnable registration = () -> registerDisableListener(plugin);
                // registerEvents runs off the global thread on an async login thread, which a regionized
                // server may reject: defer to the global thread unless we are already on it.
                if (scheduler.isGlobalThread()) {
                    registration.run();
                } else {
                    try {
                        scheduler.runOnGlobalThread(plugin, registration);
                    } catch (RuntimeException e) {
                        LOGGER.log(Level.FINE, "Could not schedule the Folia disable-listener registration", e);
                    }
                }
            }
        }
    }

    private void registerDisableListener(AuthMe plugin) {
        Server server = plugin.getServer();
        PluginManager pluginManager = server == null ? null : server.getPluginManager();
        if (pluginManager != null) {
            pluginManager.registerEvents(new DisableListener(), plugin);
        }
    }

    private CancellableTask track(ScheduledTask scheduledTask, String taskKind) {
        if (scheduledTask == null) {
            LOGGER.fine("Skipped " + taskKind + RETIRED_SUFFIX);
            return NO_OP_TASK;
        }
        TrackedTask tracked = new TrackedTask(scheduledTask);
        trackedTasks.add(tracked);
        return tracked;
    }

    /**
     * Submits a one-shot task, tracking it before submission so a fast region thread can always remove
     * it, and dropping it again if the entity scheduler is already retired. A negative {@code delay}
     * submits for the next tick; otherwise the task runs after the given delay.
     */
    private void submitOneShot(EntityScheduler scheduler, AuthMe plugin, OneShotTask tracked,
                               String taskKind, long delay) {
        trackedTasks.add(tracked);
        ScheduledTask scheduled;
        try {
            scheduled = delay < 0
                ? scheduler.run(plugin, tracked, null)
                : scheduler.runDelayed(plugin, tracked, null, atLeastOneTick(delay));
        } catch (RuntimeException e) {
            trackedTasks.remove(tracked);
            LOGGER.log(Level.FINE, "Skipped " + taskKind + " because the scheduler rejected it", e);
            return;
        }
        tracked.bind(scheduled);
        if (scheduled == null) {
            trackedTasks.remove(tracked);
            LOGGER.fine("Skipped " + taskKind + RETIRED_SUFFIX);
        }
    }

    /** Cancels every tracked task. Repeated calls after the first do nothing. */
    void shutdown() {
        if (shutdown) {
            return;
        }
        synchronized (this) {
            if (shutdown) {
                return;
            }
            shutdown = true;
            for (CancellableTask task : trackedTasks) {
                try {
                    task.cancel();
                } catch (RuntimeException e) {
                    LOGGER.log(Level.FINE, "Could not cancel a tracked Folia entity task", e);
                }
            }
            trackedTasks.clear();
        }
    }

    /** Removes itself from the tracker when cancelled so completed tasks do not accumulate. */
    private final class TrackedTask implements CancellableTask {
        private final ScheduledTask delegate;

        private TrackedTask(ScheduledTask delegate) {
            this.delegate = delegate;
        }

        @Override
        public void cancel() {
            try {
                delegate.cancel();
            } finally {
                trackedTasks.remove(this);
            }
        }
    }

    /**
     * One-shot task that removes itself from the tracker as soon as it runs, so long-lived servers do
     * not accumulate an entry for every delayed or entity task that has already completed.
     */
    private final class OneShotTask implements CancellableTask, Consumer<ScheduledTask> {
        private final Runnable task;
        // Bound right after submission on the submitting thread, read by cancel() afterwards.
        private volatile ScheduledTask delegate;

        private OneShotTask(Runnable task) {
            this.task = task;
        }

        private void bind(ScheduledTask scheduledTask) {
            this.delegate = scheduledTask;
        }

        @Override
        public void accept(ScheduledTask ignored) {
            try {
                task.run();
            } finally {
                trackedTasks.remove(this);
            }
        }

        @Override
        public void cancel() {
            ScheduledTask scheduledTask = delegate;
            if (scheduledTask != null) {
                scheduledTask.cancel();
            }
            trackedTasks.remove(this);
        }
    }

    /** Plugin disable is the signal that no further task may be submitted by this scheduler. */
    private final class DisableListener implements Listener {
        @EventHandler
        public void onPluginDisable(PluginDisableEvent event) {
            if (event.getPlugin() == lifecycleOwner) {
                shutdown();
            }
        }
    }
}
