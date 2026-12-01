package fr.xephi.authme.datasource;

import com.google.common.util.concurrent.ListeningExecutorService;
import fr.xephi.authme.data.auth.PlayerCache;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Test for the cache executor creation in {@link CacheDataSource}.
 */
class CacheDataSourceExecutorTest {

    @Test
    void shouldFallBackToBoundedPoolWhenVirtualThreadMethodIsAbsent() throws Exception {
        ListeningExecutorService executor =
            CacheDataSource.createExecutorService(true, NoVirtualThreads.class);
        try {
            String threadName = executor.submit(
                (Callable<String>) () -> Thread.currentThread().getName()).get();
            assertThat(threadName, startsWith("AuthMe-CacheLoader"));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldCreateExecutorWhenVirtualThreadsAreDisabled() {
        ListeningExecutorService executor =
            CacheDataSource.createExecutorService(false, Executors.class);
        assertThat(executor, notNullValue());
        executor.shutdownNow();
    }

    @Test
    void shouldCreateBoundedNamedDaemonPool() {
        ThreadPoolExecutor executor = CacheDataSource.createBoundedExecutor();
        try {
            assertThat(executor.getCorePoolSize(), is(CacheDataSource.CACHE_RELOAD_THREADS));
            assertThat(executor.getMaximumPoolSize(), is(CacheDataSource.CACHE_RELOAD_THREADS));
            assertThat(executor.getQueue(), instanceOf(ArrayBlockingQueue.class));
            assertThat(executor.getQueue().remainingCapacity(),
                is(CacheDataSource.CACHE_RELOAD_QUEUE_CAPACITY));
            assertThat(executor.getRejectedExecutionHandler(),
                instanceOf(ThreadPoolExecutor.AbortPolicy.class));
            Thread thread = executor.getThreadFactory().newThread(() -> { });
            assertThat(thread.isDaemon(), is(true));
            assertThat(thread.getName(), startsWith("AuthMe-CacheLoader"));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldRejectWorkOnceWorkersAndQueueAreFull() throws Exception {
        ThreadPoolExecutor executor = CacheDataSource.createBoundedExecutor();
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(CacheDataSource.CACHE_RELOAD_THREADS);
        try {
            for (int i = 0; i < CacheDataSource.CACHE_RELOAD_THREADS; ++i) {
                executor.execute(() -> {
                    started.countDown();
                    await(release);
                });
            }
            assertThat(started.await(5, TimeUnit.SECONDS), is(true));
            for (int i = 0; i < CacheDataSource.CACHE_RELOAD_QUEUE_CAPACITY; ++i) {
                executor.execute(() -> await(release));
            }

            assertThrows(RejectedExecutionException.class, () -> executor.execute(() -> { }));
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void shouldConstructCacheDataSource() {
        CacheDataSource dataSource = new CacheDataSource(
            mock(DataSource.class), mock(PlayerCache.class));
        assertThat(dataSource, notNullValue());
        dataSource.closeConnection();
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class NoVirtualThreads {
    }
}
