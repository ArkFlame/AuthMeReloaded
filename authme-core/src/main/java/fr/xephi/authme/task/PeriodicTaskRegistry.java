package fr.xephi.authme.task;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import org.bukkit.entity.Entity;

import javax.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Registers repeating tasks by key. A key can only have one live schedule, so a repeated
 * registration (e.g. after a config reload) does not leave a duplicate task behind. The interval
 * supplier is queried at registration time only; the task itself never reads settings per run.
 * Closing the registry cancels every handle it owns and rejects later registrations.
 */
public final class PeriodicTaskRegistry implements AutoCloseable {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(PeriodicTaskRegistry.class);
    private final BukkitService bukkitService;
    private final Map<String, Registration> registrations = new LinkedHashMap<>();
    private boolean closed;

    @Inject
    public PeriodicTaskRegistry(BukkitService bukkitService) {
        this.bukkitService = bukkitService;
    }

    /**
     * Registers a repeating asynchronous task, or returns the existing handle for the key.
     *
     * @param key unique identifier of the task
     * @param task the task to run
     * @param delayTicks ticks before the first run
     * @param intervalTicks supplies the period in ticks, read once at registration
     * @return the task handle, or null if the registry is closed or scheduling failed
     */
    public synchronized CancellableTask registerAsync(String key, Runnable task, long delayTicks,
                                                       LongSupplier intervalTicks) {
        Registration existing = registrations.get(key);
        if (existing != null) {
            return existing.handle;
        }
        if (closed) {
            return null;
        }
        long period = intervalTicks.getAsLong();
        CancellableTask handle = bukkitService.runTaskTimerAsynchronously(task, delayTicks, period);
        return add(key, handle, period);
    }

    /**
     * Registers a repeating task on the owning thread of an entity, or returns the existing handle.
     *
     * @param key unique identifier of the task
     * @param entity the entity whose thread owns the task
     * @param task the task to run
     * @param delayTicks ticks before the first run
     * @param intervalTicks supplies the period in ticks, read once at registration
     * @return the task handle, or null if the registry is closed or scheduling failed
     */
    public synchronized CancellableTask registerOnEntity(String key, Entity entity, Runnable task,
                                                          long delayTicks, LongSupplier intervalTicks) {
        Registration existing = registrations.get(key);
        if (existing != null) {
            return existing.handle;
        }
        if (closed) {
            return null;
        }
        long period = intervalTicks.getAsLong();
        CancellableTask handle = bukkitService.runTaskTimer(entity, task, delayTicks, period);
        return add(key, handle, period);
    }

    /** Cancels and forgets the task with the given key. Safe to call repeatedly. */
    public synchronized void cancel(String key) {
        Registration removed = registrations.remove(key);
        if (removed != null) {
            removed.handle.cancel();
        }
    }

    /** Cancels every registered task. Safe to call repeatedly. */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        // One failing handle must not leave the remaining schedules running on shutdown.
        for (Map.Entry<String, Registration> entry : registrations.entrySet()) {
            try {
                entry.getValue().handle.cancel();
            } catch (RuntimeException e) {
                logger.logException("Could not cancel periodic task '" + entry.getKey() + "':", e);
            }
        }
        registrations.clear();
    }

    /**
     * @return true if {@link #close()} has been called
     */
    public synchronized boolean isClosed() {
        return closed;
    }

    /** @return the period cached at registration, or -1 if the key has no live task */
    synchronized long getPeriodTicks(String key) {
        Registration registration = registrations.get(key);
        return registration == null ? -1 : registration.periodTicks;
    }

    private CancellableTask add(String key, CancellableTask handle, long period) {
        if (handle == null) {
            return null;
        }
        registrations.put(key, new Registration(handle, period));
        return handle;
    }

    private static final class Registration {
        private final CancellableTask handle;
        private final long periodTicks;

        private Registration(CancellableTask handle, long periodTicks) {
            this.handle = handle;
            this.periodTicks = periodTicks;
        }
    }
}
