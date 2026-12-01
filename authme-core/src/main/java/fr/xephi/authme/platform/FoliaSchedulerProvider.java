package fr.xephi.authme.platform;

import fr.xephi.authme.service.CancellableTask;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * {@link SchedulerProvider} for Folia's region-threaded servers. Folia's scheduler types are not
 * part of the Bukkit API core compiles against, so every Folia call is made reflectively. This
 * keeps core Java 8 and Spigot 1.8 safe. Instances are only created when
 * {@link SchedulerProviders#isFolia()} detects the Folia API.
 */
final class FoliaSchedulerProvider implements SchedulerProvider {

    /** One Minecraft tick lasts 50 milliseconds. */
    private static final long MILLIS_PER_TICK = 50L;

    private static final CancellableTask NO_OP_TASK = () -> { };

    private static final String GLOBAL_SCHEDULER_NAME = "global region scheduler";
    private static final String ASYNC_SCHEDULER_NAME = "async scheduler";

    private static final Method IS_GLOBAL_TICK_THREAD = findMethod(Bukkit.class, "isGlobalTickThread");

    private final LazyScheduler globalScheduler = new LazyScheduler("getGlobalRegionScheduler", true);
    private final LazyScheduler asyncScheduler = new LazyScheduler("getAsyncScheduler", false);

    @Override
    public boolean isGlobalThread() {
        // Bukkit#isPrimaryThread throws on Folia, so never use it as a fallback here.
        return IS_GLOBAL_TICK_THREAD != null && Boolean.TRUE.equals(invoke(IS_GLOBAL_TICK_THREAD, null));
    }

    @Override
    public void runOnGlobalThread(Plugin plugin, Runnable task) {
        SchedulerHandle handle = globalScheduler.get();
        schedule(plugin, handle, handle.runOnce, GLOBAL_SCHEDULER_NAME, plugin, toConsumer(task));
    }

    @Override
    public CancellableTask runDelayedOnGlobalThread(Plugin plugin, Runnable task, long delayTicks) {
        SchedulerHandle handle = globalScheduler.get();
        return schedule(plugin, handle, handle.runDelayed, GLOBAL_SCHEDULER_NAME,
            plugin, toConsumer(task), Math.max(1L, delayTicks));
    }

    @Override
    public CancellableTask runAtFixedRateOnGlobalThread(Plugin plugin, Runnable task,
                                                         long delayTicks, long periodTicks) {
        return scheduleRepeating(plugin, globalScheduler.get(), GLOBAL_SCHEDULER_NAME, delayTicks, periodTicks, task);
    }

    @Override
    public CancellableTask runAsync(Plugin plugin, Runnable task) {
        SchedulerHandle handle = asyncScheduler.get();
        return schedule(plugin, handle, handle.runOnce, ASYNC_SCHEDULER_NAME, plugin, toConsumer(task));
    }

    @Override
    public CancellableTask runAsyncTimer(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
        return scheduleRepeating(plugin, asyncScheduler.get(), ASYNC_SCHEDULER_NAME, delayTicks, periodTicks, task);
    }

    private static CancellableTask scheduleRepeating(Plugin plugin, SchedulerHandle handle, String schedulerName,
                                                     long delayTicks, long periodTicks, Runnable task) {
        return schedule(plugin, handle, handle.runAtFixedRate, schedulerName, plugin, toConsumer(task),
            delayTicks * MILLIS_PER_TICK, periodTicks * MILLIS_PER_TICK, TimeUnit.MILLISECONDS);
    }

    /** Resolves a Folia scheduler and its method handles once, then reuses them for every task. */
    private static final class SchedulerHandle {

        private final Object scheduler;
        private final Method runOnce;
        private final Method runDelayed;
        private final Method runAtFixedRate;

        SchedulerHandle(Object scheduler, boolean global) {
            this.scheduler = scheduler;
            this.runOnce = findMethod(scheduler, global ? "run" : "runNow", Plugin.class, Consumer.class);
            this.runDelayed = global
                ? findMethod(scheduler, "runDelayed", Plugin.class, Consumer.class, long.class) : null;
            this.runAtFixedRate = findMethod(scheduler, "runAtFixedRate", Plugin.class, Consumer.class,
                long.class, long.class, TimeUnit.class);
        }
    }

    /** Resolves a Folia scheduler from Bukkit on first use and caches the result. */
    private static final class LazyScheduler {

        private final String getterName;
        private final boolean global;
        private volatile SchedulerHandle handle;
        private volatile boolean resolved;

        LazyScheduler(String getterName, boolean global) {
            this.getterName = getterName;
            this.global = global;
        }

        SchedulerHandle get() {
            if (!resolved) {
                synchronized (this) {
                    if (!resolved) {
                        Method getter = findMethod(Bukkit.class, getterName);
                        Object scheduler = getter == null ? null : invoke(getter, null);
                        handle = new SchedulerHandle(scheduler, global);
                        resolved = true;
                    }
                }
            }
            return handle;
        }
    }

    /** Resolves a public method on a class or instance receiver, returning null if absent. */
    private static Method findMethod(Object receiver, String name, Class<?>... parameterTypes) {
        if (receiver == null) {
            return null;
        }
        Class<?> owner = receiver instanceof Class<?> ? (Class<?>) receiver : receiver.getClass();
        try {
            return owner.getMethod(name, parameterTypes);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    static Object invoke(Method method, Object receiver, Object... arguments) {
        try {
            return method.invoke(receiver, arguments);
        } catch (Exception e) {
            ReflectionFailureLogger.logOnce("Folia#" + method.getName(), e);
            return null;
        }
    }

    private static Consumer<Object> toConsumer(Runnable task) {
        return ignored -> task.run();
    }

    /** Invokes a resolved scheduler method, or warns and returns a no-op handle when unavailable. */
    private static CancellableTask schedule(Plugin plugin, SchedulerHandle handle, Method method,
                                            String schedulerName, Object... arguments) {
        if (method == null) {
            plugin.getLogger().warning("Folia " + schedulerName + " is unavailable; skipping scheduled task");
            return NO_OP_TASK;
        }
        try {
            Object scheduledTask = method.invoke(handle.scheduler, arguments);
            Method cancel = findMethod(scheduledTask, "cancel");
            return cancel == null ? NO_OP_TASK : () -> invoke(cancel, scheduledTask);
        } catch (Exception e) {
            plugin.getLogger().warning("Folia " + schedulerName + " rejected a task: " + e);
            return NO_OP_TASK;
        }
    }
}
