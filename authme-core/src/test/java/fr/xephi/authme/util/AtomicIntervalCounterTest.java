package fr.xephi.authme.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link AtomicIntervalCounter}, including its concurrent interval semantics.
 */
class AtomicIntervalCounterTest {

    @Test
    void shouldTriggerOnThresholdAndStartFreshAfterwards() {
        AtomicIntervalCounter counter = new AtomicIntervalCounter(2, 60_000);

        assertThat(counter.handle(), equalTo(false));
        assertThat(counter.handle(), equalTo(false));
        assertThat(counter.handle(), equalTo(true));
        assertThat(counter.handle(), equalTo(false));
    }

    @Test
    void shouldRestartWindowAfterInterval() throws InterruptedException {
        AtomicIntervalCounter counter = new AtomicIntervalCounter(2, 20);

        assertThat(counter.handle(), equalTo(false));
        Thread.sleep(30);
        assertThat(counter.handle(), equalTo(false));
        assertThat(counter.handle(), equalTo(false));
        assertThat(counter.handle(), equalTo(true));
    }

    @Test
    void shouldResetExplicitly() {
        AtomicIntervalCounter counter = new AtomicIntervalCounter(1, 60_000);

        assertThat(counter.handle(), equalTo(false));
        counter.reset();
        assertThat(counter.handle(), equalTo(false));
    }

    @Test
    void shouldCountAllConcurrentHandles() throws Exception {
        int threads = 10;
        int callsPerThread = 20;
        int threshold = threads - 1;
        AtomicIntervalCounter counter = new AtomicIntervalCounter(threshold, 60_000);
        AtomicInteger triggered = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>(threads);
            for (int i = 0; i < threads; ++i) {
                futures.add(executor.submit(() -> {
                    start.await();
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
