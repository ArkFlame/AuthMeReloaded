package fr.xephi.authme.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test for {@link AtomicIntervalCounter}, including its concurrent interval semantics.
 * Time is advanced explicitly through a fake clock, so no test depends on wall-clock timing.
 */
class AtomicIntervalCounterTest {

    @Test
    void shouldTriggerOnThresholdAndStartFreshAfterwards() {
        AtomicLong time = new AtomicLong(1_000);
        AtomicIntervalCounter counter = new AtomicIntervalCounter(2, 60_000, time::get);

        assertThat(counter.handle(), equalTo(false));
        assertThat(counter.handle(), equalTo(false));
        assertThat(counter.handle(), equalTo(true));
        assertThat(counter.handle(), equalTo(false));
    }

    @Test
    void shouldRestartWindowAfterInterval() {
        AtomicLong time = new AtomicLong(1_000);
        AtomicIntervalCounter counter = new AtomicIntervalCounter(2, 20, time::get);

        assertThat(counter.handle(), equalTo(false));
        assertThat(counter.handle(), equalTo(false));

        time.set(1_021);
        assertThat(counter.handle(), equalTo(false));
        assertThat(counter.handle(), equalTo(false));
        assertThat(counter.handle(), equalTo(true));
    }

    @Test
    void shouldUseStrictIntervalBoundary() {
        AtomicLong atBoundaryTime = new AtomicLong(1_000);
        AtomicIntervalCounter atBoundary = new AtomicIntervalCounter(1, 20, atBoundaryTime::get);
        assertThat(atBoundary.handle(), equalTo(false));
        atBoundaryTime.set(1_020);
        assertThat(atBoundary.handle(), equalTo(true));

        AtomicLong pastBoundaryTime = new AtomicLong(1_000);
        AtomicIntervalCounter pastBoundary = new AtomicIntervalCounter(1, 20, pastBoundaryTime::get);
        assertThat(pastBoundary.handle(), equalTo(false));
        pastBoundaryTime.set(1_021);
        assertThat(pastBoundary.handle(), equalTo(false));
    }

    @Test
    void shouldResetExplicitly() {
        AtomicLong time = new AtomicLong(1_000);
        AtomicIntervalCounter counter = new AtomicIntervalCounter(1, 60_000, time::get);

        assertThat(counter.handle(), equalTo(false));
        counter.reset();
        assertThat(counter.handle(), equalTo(false));
    }

    @Test
    void shouldCountAllConcurrentHandles() throws Exception {
        int threads = 10;
        int callsPerThread = 20;
        int threshold = threads - 1;
        AtomicLong time = new AtomicLong(1_000);
        AtomicIntervalCounter counter = new AtomicIntervalCounter(threshold, 60_000, time::get);
        AtomicInteger triggered = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>(threads);
            for (int i = 0; i < threads; ++i) {
                futures.add(executor.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS), "worker did not start");
                    for (int j = 0; j < callsPerThread; ++j) {
                        if (counter.handle()) {
                            triggered.incrementAndGet();
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            executor.shutdownNow();
        }

        // Every threshold+1 handles must trigger exactly once, regardless of thread interleaving
        assertThat(triggered.get(), equalTo(threads * callsPerThread / (threshold + 1)));
    }
}
