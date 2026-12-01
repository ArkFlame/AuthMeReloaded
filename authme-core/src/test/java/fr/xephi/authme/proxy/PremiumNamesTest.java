package fr.xephi.authme.proxy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Contract tests for chunked premium-list parsing, persistence and malformed/empty payload handling. */
class PremiumNamesTest {

    private static final Path CACHE = Path.of("premium_names.cache");

    @Test
    void shouldReplaceNamesFromSingleChunk() {
        PremiumNames names = new PremiumNamesFixture().newNames();

        names.handleChunk("0:1:Notch,Jeb_");

        assertTrue(names.contains("notch"));
        assertTrue(names.contains("jeb_"));
    }

    @Test
    void shouldBufferChunksUntilLastAndDiscardOutOfOrderOnes() {
        PremiumNamesFixture fixture = new PremiumNamesFixture();
        PremiumNames names = fixture.newNames();

        names.handleChunk("broken");
        assertTrue(fixture.warnings().size() >= 1, "malformed payload must be reported");
        assertFalse(names.contains("notch"));

        names.handleChunk("0:0:Notch");
        assertFalse(names.contains("notch"), "non-final chunk must not be applied yet");

        names.handleChunk("1:1:Jeb_");
        assertTrue(names.contains("notch"));
        assertTrue(names.contains("jeb_"));

        names.handleChunk("2:1:Herobrine");
        assertFalse(names.contains("herobrine"));
    }

    @Test
    void shouldIgnoreNamesThatNormalizeToEmpty() {
        Function<String, String> droppingNormalizer = name -> "x".equals(name) ? "" : name;
        PremiumNames names = new PremiumNamesFixture().newNames(droppingNormalizer);

        names.handleChunk("0:1:x,y");

        assertFalse(names.contains(""));
        assertTrue(names.contains("y"));
    }

    @Test
    void shouldCoalesceRapidMutationsIntoOneScheduledFlush(@TempDir Path dir) {
        ControlledExecutor executor = new ControlledExecutor();
        PremiumNames names = new PremiumNamesFixture().newNames(dir, executor);

        for (int i = 0; i < 100; ++i) {
            names.add("name" + i);
        }
        assertEquals(1, executor.queuedCount(), "mutations must be coalesced into one flush task");

        executor.runOne();
        names.remove("name1");
        assertEquals(1, executor.queuedCount(), "a later mutation must schedule a fresh flush task");
        names.shutdown();
    }

    @Test
    void shouldFlushFinalStateOnShutdownWithoutRunningQueuedTasks(@TempDir Path dir) throws Exception {
        ControlledExecutor executor = new ControlledExecutor();
        PremiumNames names = new PremiumNamesFixture().newNames(dir, executor);

        names.add("zoe");
        names.add("amy");
        assertEquals(1, executor.queuedCount());
        assertTrue(Files.notExists(dir.resolve(CACHE)), "no disk I/O should happen on the proxy thread");

        names.shutdown();

        assertTrue(executor.isShutdown(), "dedicated flush executor must be closed");
        assertTrue(executor.awaitTimeoutNanos > 0
            && executor.awaitTimeoutNanos <= TimeUnit.SECONDS.toNanos(10), "shutdown wait must be bounded");
        assertEquals(Set.of("amy", "zoe"), Set.copyOf(readCache(dir)));
    }

    @Test
    void shouldNotLoseFinalAddOrRemoveOnShutdown(@TempDir Path dir) throws Exception {
        ControlledExecutor executor = new ControlledExecutor();
        PremiumNames names = new PremiumNamesFixture().newNames(dir, executor);

        names.add("alice");
        names.add("bob");
        names.remove("bob");
        names.add("carol");
        names.shutdown();

        assertEquals(Set.of("alice", "carol"), Set.copyOf(readCache(dir)));
        assertTrue(names.contains("carol"));
        assertFalse(names.contains("bob"));
    }

    @Test
    void shouldCloseOnlyOnce(@TempDir Path dir) throws Exception {
        ControlledExecutor executor = new ControlledExecutor();
        PremiumNames names = new PremiumNamesFixture().newNames(dir, executor);
        names.add("alice");

        names.shutdown();
        names.shutdown();

        assertEquals(1, executor.shutdownCalls, "shutdown must be idempotent");
        assertEquals(List.of("alice"), readCache(dir));
    }

    @Test
    void shouldKeepMembershipConsistentUnderConcurrentAddRemove() throws Exception {
        PremiumNames names = new PremiumNamesFixture().newNames();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> futures = new ArrayList<>(4);
            for (int worker = 0; worker < 4; ++worker) {
                int offset = worker * 50;
                futures.add(pool.submit(() -> {
                    for (int i = 0; i < 50; ++i) {
                        String name = "p" + (offset + i);
                        names.add(name);
                        if (i % 2 == 0) {
                            names.remove(name);
                        }
                    }
                }));
            }
            for (Future<?> future : futures) {
                future.get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        for (int i = 0; i < 200; ++i) {
            assertEquals(i % 2 != 0, names.contains("p" + i));
        }
    }

    @Test
    void shouldResubmitAfterRejectedFlush(@TempDir Path dir) throws Exception {
        ControlledExecutor executor = new ControlledExecutor();
        PremiumNames names = new PremiumNamesFixture().newNames(dir, executor);

        executor.rejectNext = true;
        names.add("alice");
        assertEquals(0, executor.queuedCount(), "rejected flush must not latch the schedule flag");

        names.add("bob");
        assertEquals(1, executor.queuedCount(), "next mutation must resubmit the flush");

        names.shutdown();
        assertEquals(Set.of("alice", "bob"), Set.copyOf(readCache(dir)));
    }

    private static List<String> readCache(Path dir) throws Exception {
        return Files.readAllLines(dir.resolve(CACHE), StandardCharsets.UTF_8);
    }

    /** Records tasks instead of running them, so flush and shutdown ordering is deterministic. */
    private static final class ControlledExecutor extends AbstractExecutorService {
        private final List<Runnable> queued = new ArrayList<>();
        private int shutdownCalls;
        private boolean shutdown;
        private boolean terminated;
        private long awaitTimeoutNanos = -1;
        private boolean rejectNext;

        @Override
        public void execute(Runnable command) {
            if (rejectNext) {
                rejectNext = false;
                throw new RejectedExecutionException("transient rejection");
            }
            if (shutdown) {
                throw new RejectedExecutionException("executor closed");
            }
            queued.add(command);
        }

        @Override
        public void shutdown() {
            ++shutdownCalls;
            shutdown = true;
            terminated = true;
        }

        @Override
        public List<Runnable> shutdownNow() {
            shutdown = true;
            terminated = true;
            List<Runnable> pending = new ArrayList<>(queued);
            queued.clear();
            return pending;
        }

        @Override
        public boolean isShutdown() {
            return shutdown;
        }

        @Override
        public boolean isTerminated() {
            return terminated;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            awaitTimeoutNanos = unit.toNanos(timeout);
            return terminated;
        }

        void runOne() {
            queued.remove(0).run();
        }

        int queuedCount() {
            return queued.size();
        }
    }
}
