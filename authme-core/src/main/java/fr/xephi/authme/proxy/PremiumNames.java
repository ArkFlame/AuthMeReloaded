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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/**
 * Shared helper for the verified premium-name set: keeps the in-memory names in sync with the
 * backend messages and persists them across restarts. Names are stored normalized by callers.
 * Each proxy module supplies its own logger and name-normalization function.
 */
public class PremiumNames {

    /** Minimal logging bridge so each proxy module keeps using its own logger API. */
    public interface LoggerAdapter {
        void info(String message);

        void warning(String message);
    }

    private final LoggerAdapter logger;
    private final Function<String, String> nameNormalizer;
    private final ScheduledExecutorService executor;
    private final Path cacheFile;
    private volatile Set<String> names = ConcurrentHashMap.newKeySet();
    private Set<String> listBuffer = ConcurrentHashMap.newKeySet();
    private int expectedChunk = -1;
    private final AtomicBoolean flushRequested = new AtomicBoolean();
    private final AtomicBoolean flushScheduled = new AtomicBoolean();

    public PremiumNames(Path dataDirectory, LoggerAdapter logger, ScheduledExecutorService executor,
                        Function<String, String> nameNormalizer) {
        this.logger = logger;
        this.nameNormalizer = nameNormalizer;
        this.executor = executor;
        this.cacheFile = dataDirectory != null ? dataDirectory.resolve("premium_names.cache") : null;
        if (cacheFile != null) {
            loadCache();
        }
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
            logger.warning("Failed to load premium names cache: " + e.getMessage());
        }
    }

    /**
     * Marks the cache dirty and schedules at most one flush at a time. Membership changes are O(1)
     * on the concurrent set; the file rewrite is coalesced instead of one task per name.
     */
    private void saveAsync() {
        if (cacheFile == null) {
            return;
        }
        flushRequested.set(true);
        if (flushScheduled.compareAndSet(false, true)) {
            scheduleFlush();
        }
    }

    private void scheduleFlush() {
        try {
            executor.execute(this::flushLoop);
        } catch (RuntimeException e) {
            flushScheduled.set(false);
            logger.warning("Failed to schedule premium names cache save: " + e.getMessage());
        }
    }

    private void flushLoop() {
        try {
            // A single task drains every change that arrived while it was running. Capture the
            // volatile set reference, not a copy: the concurrent set is safe to iterate while
            // add/remove mutate it, and replace() publishes a fresh set that the next pass sees.
            while (flushRequested.getAndSet(false)) {
                writeSnapshot(names);
            }
        } finally {
            // A mutation arriving between the last getAndSet and this reset must not be lost.
            flushScheduled.set(false);
            if (flushRequested.get() && flushScheduled.compareAndSet(false, true)) {
                scheduleFlush();
            }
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
            logger.warning("Failed to save premium names cache: " + e.getMessage());
        }
    }
}
