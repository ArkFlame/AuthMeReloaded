package fr.xephi.authme.proxy;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Shared helper for the verified premium-name set: keeps the in-memory names in sync with the
 * backend messages and persists them across restarts. Names are stored normalized by callers.
 * Each proxy module supplies its own logger and name-normalization function.
 */
public class PremiumNames {

    private static final long FLUSH_SHUTDOWN_TIMEOUT_SECONDS = 5;

    /** Minimal logging bridge so each proxy module keeps using its own logger API. */
    public interface LoggerAdapter {
        void info(String message);

        void warning(String message);
    }

    private final LoggerAdapter logger;
    private final Function<String, String> nameNormalizer;
    private final ExecutorService flushExecutor;
    private final Path cacheFile;
    private volatile Set<String> names = ConcurrentHashMap.newKeySet();
    private Set<String> listBuffer = ConcurrentHashMap.newKeySet();
    private int expectedChunk = -1;
    private final Object flushLock = new Object();
    private boolean dirty;
    private boolean flushScheduled;
    private boolean closed;

    /**
     * @param proxyScheduler retained for source compatibility; disk flushes no longer use the
     *                       proxy's single-thread retry scheduler
     */
    public PremiumNames(Path dataDirectory, LoggerAdapter logger, ScheduledExecutorService proxyScheduler,
                        Function<String, String> nameNormalizer) {
        this(dataDirectory, logger, nameNormalizer, newFlushExecutor());
    }

    PremiumNames(Path dataDirectory, LoggerAdapter logger, Function<String, String> nameNormalizer,
                 ExecutorService flushExecutor) {
        this.logger = logger;
        this.nameNormalizer = nameNormalizer;
        this.flushExecutor = flushExecutor;
        this.cacheFile = dataDirectory != null ? dataDirectory.resolve("premium_names.cache") : null;
        if (cacheFile != null) {
            loadCache();
        }
    }

    private static ExecutorService newFlushExecutor() {
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "authme-premium-names-flush");
            thread.setDaemon(true);
            return thread;
        };
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1), factory);
    }

    public boolean contains(String name) {
        return names.contains(name);
    }

    public void add(String name) {
        names.add(name);
        saveAsync();
    }

    public void remove(String name) {
        names.remove(name);
        saveAsync();
    }

    public void replaceFromCsv(String csv) {
        Set<String> newNames = ConcurrentHashMap.newKeySet();
        addNormalized(newNames, csv);
        replace(newNames);
    }

    public synchronized void handleChunk(String payload) {
        String[] parts = payload.split(":", 3);
        int sequence;
        try {
            sequence = parts.length < 3 ? -1 : Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            sequence = -1;
        }
        if (sequence < 0) {
            logger.warning("Malformed premium.list.chunk payload: " + payload);
            return;
        }
        if (sequence == 0) {
            listBuffer = ConcurrentHashMap.newKeySet();
            expectedChunk = 0;
        }
        if (sequence != expectedChunk) {
            logger.warning("Discarding premium list: received chunk " + sequence + " instead of " + expectedChunk);
            listBuffer = ConcurrentHashMap.newKeySet();
            expectedChunk = -1;
            return;
        }
        ++expectedChunk;
        addNormalized(listBuffer, parts[2]);
        if ("1".equals(parts[1])) {
            replace(listBuffer);
            listBuffer = ConcurrentHashMap.newKeySet();
            expectedChunk = -1;
        }
    }

    private void replace(Set<String> newNames) {
        names = newNames;
        logger.info("Premium list received from backend: " + names.size() + " premium player(s)");
        saveAsync();
    }

    private void addNormalized(Collection<String> target, String csv) {
        for (String name : csv.split(",")) {
            if (name.isEmpty()) {
                continue;
            }
            String normalized = nameNormalizer.apply(name.trim());
            if (!normalized.isEmpty()) {
                target.add(normalized);
            }
        }
    }

    private void loadCache() {
        try {
            Set<String> loaded = ConcurrentHashMap.newKeySet();
            for (String line : Files.readAllLines(cacheFile, StandardCharsets.UTF_8)) {
                String name = line.trim();
                if (!name.isEmpty()) {
                    loaded.add(name);
                }
            }
            names = loaded;
            logger.info("Loaded " + loaded.size() + " premium username(s) from cache");
        } catch (NoSuchFileException ignored) {
            // No cache yet — first startup
        } catch (IOException e) {
            logger.warning("Failed to load premium names cache " + cacheFile + ": " + e.getMessage());
        }
    }

    /**
     * Marks the cache dirty and schedules at most one flush at a time on the dedicated executor.
     * Membership changes are O(1) on the concurrent set; the file rewrite is coalesced instead
     * of one task per name.
     */
    private void saveAsync() {
        if (cacheFile == null) {
            return;
        }
        boolean submit;
        synchronized (flushLock) {
            dirty = true;
            submit = !closed && !flushScheduled;
            if (submit) {
                flushScheduled = true;
            }
        }
        if (submit) {
            submitFlush();
        }
    }

    private void submitFlush() {
        try {
            flushExecutor.execute(this::flushLoop);
        } catch (RejectedExecutionException e) {
            // An already queued flush drains the dirty flag; shutdown also writes the final state.
            // If the executor was shut down while the cache stayed open, reset the latch so the
            // next mutation can submit again instead of staying latched forever.
            synchronized (flushLock) {
                if (!closed) {
                    flushScheduled = false;
                }
            }
            logger.warning("Could not schedule premium names cache flush for " + cacheFile + ": " + e.getMessage());
        }
    }

    private boolean takeDirty() {
        synchronized (flushLock) {
            if (!dirty) {
                return false;
            }
            dirty = false;
            return true;
        }
    }

    private void flushLoop() {
        try {
            // A single task drains every change that arrived while it was running. Capture the
            // volatile set reference, not a copy: the concurrent set is safe to iterate while
            // add/remove mutate it, and replace() publishes a fresh set that the next pass sees.
            while (takeDirty()) {
                writeSnapshot(names);
            }
        } finally {
            boolean submit;
            synchronized (flushLock) {
                flushScheduled = false;
                submit = dirty && !closed;
                if (submit) {
                    flushScheduled = true;
                }
            }
            // A mutation arriving between the last takeDirty and this reset must not be lost.
            if (submit) {
                submitFlush();
            }
        }
    }

    /** Flushes pending changes and closes the dedicated executor. Safe to call more than once. */
    public void shutdown() {
        synchronized (flushLock) {
            if (closed) {
                return;
            }
            closed = true;
        }
        flushExecutor.shutdown();
        try {
            if (!flushExecutor.awaitTermination(FLUSH_SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                flushExecutor.shutdownNow();
                logger.warning("Timed out after " + FLUSH_SHUTDOWN_TIMEOUT_SECONDS
                    + "s waiting for premium names cache flushes to " + cacheFile + "; forcing shutdown");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            flushExecutor.shutdownNow();
            logger.warning("Interrupted while waiting for premium names cache flushes to " + cacheFile
                + "; forcing shutdown");
        }
        if (cacheFile != null) {
            // No queued task may be discarded by shutdown: write the latest set on the caller.
            writeSnapshot(names);
        }
    }

    private void writeSnapshot(Set<String> snapshot) {
        Path tmp = cacheFile.resolveSibling(cacheFile.getFileName() + ".tmp");
        try (BufferedWriter writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            for (String name : snapshot) {
                writer.write(name);
                writer.newLine();
            }
            Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            logger.warning("Failed to save premium names cache " + cacheFile + ": " + e.getMessage());
        }
    }
}
