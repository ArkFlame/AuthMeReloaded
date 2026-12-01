package fr.xephi.authme.proxy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Contract tests for chunked premium-list parsing and malformed/empty payload handling. */
class PremiumNamesTest {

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
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        PremiumNames names = new PremiumNamesFixture().newNames(dir, executor);

        for (int i = 0; i < 100; ++i) {
            names.add("name" + i);
        }
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(executor, times(1)).execute(task.capture());

        task.getValue().run(); // completes the flush and releases the scheduling guard
        names.remove("name1");
        verify(executor, times(2)).execute(any(Runnable.class));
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
}
