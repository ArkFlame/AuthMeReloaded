package fr.xephi.authme.data.limbo.persistence;

import ch.jalu.injector.factory.Factory;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.limbo.LimboPlayer;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.LimboSettings;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Handles the persistence of LimboPlayers.
 * <p>
 * Reads are served from a bounded in-memory snapshot; a cache miss delegates the disk load to the
 * same single-thread, bounded executor. Writes and deletions are coalesced there as well, so join,
 * login and quit threads never perform JSON I/O. {@link #flush()} and {@link #shutdown()} guarantee
 * that pending state reaches the disk, including on a clean JVM shutdown.
 */
public class LimboPersistence implements SettingsDependent {

    private static final int MAX_CACHED_PLAYERS = 256;
    private static final int WRITE_QUEUE_CAPACITY = 1024;
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 10L;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(LimboPersistence.class);

    private final Factory<LimboPersistenceHandler> handlerFactory;
    private volatile LimboPersistenceHandler handler;

    private final Object cacheLock = new Object();
    private final Map<UUID, LimboPlayer> cache = new LinkedHashMap<UUID, LimboPlayer>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, LimboPlayer> eldest) {
            return size() > MAX_CACHED_PLAYERS;
        }
    };

    private final Object writeLock = new Object();
    private final Map<Player, PendingWrite> pendingWrites = new ConcurrentHashMap<>();
    private final Set<Player> writeScheduled = ConcurrentHashMap.newKeySet();
    /** Invalidates write tasks queued before a reload so they cannot touch the new handler's state. */
    private volatile long writeGeneration;
    private final ThreadPoolExecutor writer = createWriter();
    private volatile boolean shuttingDown;
    private volatile Thread shutdownHook;

    @Inject
    LimboPersistence(Settings settings, Factory<LimboPersistenceHandler> handlerFactory) {
        this.handlerFactory = handlerFactory;
        reload(settings);
        Thread hook = new Thread(this::shutdown, "AuthMe-limbo-flush");
        shutdownHook = hook;
        try {
            Runtime.getRuntime().addShutdownHook(hook);
        } catch (IllegalStateException | SecurityException e) {
            logger.warning("Could not register limbo shutdown hook: " + e.getMessage());
        }
    }

    /**
     * Loads the player's persisted limbo into the cache from the (already asynchronous) join thread,
     * so the subsequent main-thread join callback only reads memory. The disk read itself runs on
     * the write-behind executor; this method only waits for its result.
     *
     * @param player the joining player
     */
    public void preload(Player player) {
        getLimboPlayer(player);
    }

    /**
     * Retrieves the LimboPlayer for the given player if available. A cache miss is loaded on the
     * write-behind executor and published through the memory cache; the calling thread never reads
     * a file itself.
     *
     * @param player the player to retrieve the LimboPlayer for
     * @return the player's limbo player, or null if not available
     */
    public LimboPlayer getLimboPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        LimboPlayer cached = readCache(uuid);
        if (cached != null) {
            return cached;
        }
        return loadIntoCache(player, uuid);
    }

    /**
     * Performs the disk read on the write-behind executor and waits for its bounded result. The
     * snapshot is only published if no newer value was cached while the read was queued.
     *
     * @param player the player whose data should be loaded
     * @param uuid   the player's UUID
     * @return the loaded limbo, or null when nothing is persisted
     */
    private LimboPlayer loadIntoCache(Player player, UUID uuid) {
        CountDownLatch loaded = new CountDownLatch(1);
        execute(() -> {
            try {
                LimboPlayer fromDisk = readFromDisk(player);
                if (fromDisk != null) {
                    synchronized (cacheLock) {
                        cache.putIfAbsent(uuid, fromDisk);
                    }
                }
            } finally {
                loaded.countDown();
            }
        });
        try {
            if (!loaded.await(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                logger.warning("Timed out loading limbo data for '" + player.getName() + "'");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return readCache(uuid);
    }

    /**
     * Saves the given LimboPlayer for the provided player. The write is queued on the write-behind
     * executor; repeated saves for the same player are coalesced to the most recent snapshot.
     *
     * @param player the player to save the LimboPlayer for
     * @param limbo the limbo player to save
     */
    public void saveLimboPlayer(Player player, LimboPlayer limbo) {
        writeCache(player.getUniqueId(), limbo);
        if (shuttingDown) {
            writeToDisk(new PendingWrite(player, limbo));
            return;
        }
        synchronized (writeLock) {
            pendingWrites.put(player, new PendingWrite(player, limbo));
            if (writeScheduled.add(player)) {
                long generation = writeGeneration;
                execute(() -> writePending(player, generation));
            }
        }
    }

    /**
     * Removes the LimboPlayer for the given player. The in-memory entry is invalidated immediately;
     * the disk removal is queued after any write already pending for this player.
     *
     * @param player the player whose LimboPlayer should be removed
     */
    public void removeLimboPlayer(Player player) {
        invalidateCache(player.getUniqueId());
        synchronized (writeLock) {
            pendingWrites.remove(player);
        }
        Runnable deletion = () -> {
            try {
                handler.removeLimboPlayer(player);
            } catch (Exception e) {
                logger.logException("Could not remove LimboPlayer for '" + player.getName() + "'", e);
            }
        };
        if (shuttingDown) {
            deletion.run();
        } else {
            execute(deletion);
        }
    }

    /**
     * Writes all queued snapshots on the caller thread and waits for in-flight write-behind tasks.
     */
    public void flush() {
        Collection<PendingWrite> toFlush;
        synchronized (writeLock) {
            toFlush = new ArrayList<>(pendingWrites.values());
            pendingWrites.clear();
        }
        for (PendingWrite write : toFlush) {
            writeToDisk(write);
        }
        if (writer.isShutdown()) {
            return;
        }
        CountDownLatch barrier = new CountDownLatch(1);
        try {
            writer.execute(barrier::countDown);
            if (!barrier.await(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                logger.warning("Timed out waiting for limbo disk writes");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RejectedExecutionException e) {
            // Writer stopped concurrently; all queued work was drained during shutdown.
        }
    }

    /**
     * Flushes pending state and stops the write-behind executor. Safe to call more than once.
     */
    public void shutdown() {
        shuttingDown = true;
        Thread hook = shutdownHook;
        shutdownHook = null;
        if (hook != null) {
            try {
                Runtime.getRuntime().removeShutdownHook(hook);
            } catch (IllegalStateException | SecurityException ignored) {
                // The JVM is already shutting down and this is the hook itself.
            }
        }
        flush();
        writer.shutdown();
        try {
            if (!writer.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                writer.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            writer.shutdownNow();
        }
        synchronized (cacheLock) {
            cache.clear();
        }
    }

    @Override
    public void reload(Settings settings) {
        LimboPersistenceType persistenceType = settings.getProperty(LimboSettings.LIMBO_PERSISTENCE_TYPE);
        if (handler != null && handler.getType() != persistenceType) {
            logger.info("Limbo persistence type has changed! Note that the data is not converted.");
        }
        if (handler != null) {
            flush();
        }
        synchronized (cacheLock) {
            cache.clear();
        }
        synchronized (writeLock) {
            writeGeneration++;
            pendingWrites.clear();
            writeScheduled.clear();
        }
        handler = handlerFactory.newInstance(persistenceType.getImplementationClass());
    }

    private LimboPlayer readFromDisk(Player player) {
        try {
            return handler.getLimboPlayer(player);
        } catch (Exception e) {
            logger.logException("Could not get LimboPlayer for '" + player.getName() + "'", e);
            return null;
        }
    }

    private void writePending(Player player, long generation) {
        PendingWrite write;
        synchronized (writeLock) {
            if (generation != writeGeneration) {
                // Reload dropped this task's snapshot; leave the current generation's state untouched.
                return;
            }
            writeScheduled.remove(player);
            write = pendingWrites.remove(player);
        }
        if (write != null) {
            writeToDisk(write);
        }
    }

    private void writeToDisk(PendingWrite write) {
        try {
            handler.saveLimboPlayer(write.player, write.limbo);
        } catch (Exception e) {
            logger.logException("Could not save LimboPlayer for '" + write.player.getName() + "'", e);
        }
    }

    private void execute(Runnable task) {
        try {
            writer.execute(task);
        } catch (RejectedExecutionException e) {
            // Executor is already shutting down: run on the caller thread rather than lose the change.
            task.run();
        }
    }

    private LimboPlayer readCache(UUID uuid) {
        synchronized (cacheLock) {
            return cache.get(uuid);
        }
    }

    private void writeCache(UUID uuid, LimboPlayer limbo) {
        synchronized (cacheLock) {
            cache.put(uuid, limbo);
        }
    }

    private void invalidateCache(UUID uuid) {
        synchronized (cacheLock) {
            cache.remove(uuid);
        }
    }

    private static ThreadPoolExecutor createWriter() {
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "AuthMe-limbo-write-behind");
            thread.setDaemon(true);
            return thread;
        };
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(WRITE_QUEUE_CAPACITY), factory,
            new ThreadPoolExecutor.CallerRunsPolicy());
    }

    private static final class PendingWrite {
        private final Player player;
        private final LimboPlayer limbo;

        private PendingWrite(Player player, LimboPlayer limbo) {
            this.player = player;
            this.limbo = limbo;
        }
    }
}
