package fr.xephi.authme.datasource;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static fr.xephi.authme.TestHelper.auth;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Focused tests for cache lookups and cross-thread visibility in {@link CacheDataSource}.
 */
class CacheDataSourceTest {

    private DataSource source;
    private CacheDataSource dataSource;

    @BeforeEach
    void setUp() {
        source = mock(DataSource.class);
        dataSource = new CacheDataSource(source, mock(PlayerCache.class));
    }

    @AfterEach
    void tearDown() {
        dataSource.closeConnection();
    }

    @Test
    void shouldNotRepeatSourceLookupOnCacheHit() {
        PlayerAuth stored = auth("playerone");
        when(source.getAuth("playerone")).thenReturn(stored);

        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(stored));
        assertThat(dataSource.getAuth("PLAYERONE"), sameInstance(stored));

        verify(source, times(1)).getAuth("playerone");
    }

    @Test
    void shouldReportCachedAuthSize() {
        PlayerAuth stored = auth("playerone");
        when(source.getAuth("playerone")).thenReturn(stored);

        assertThat(dataSource.cachedAuthSize(), equalTo(0L));
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(stored));
        assertThat(dataSource.cachedAuthSize(), equalTo(1L));
    }

    @Test
    void shouldInvalidateCachedAuthsOnReload() {
        PlayerAuth oldAuth = auth("playerone");
        PlayerAuth reloadedAuth = auth("playerone");
        when(source.getAuth("playerone")).thenReturn(oldAuth, reloadedAuth);
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(oldAuth));

        dataSource.reload();

        verify(source).reload();
        assertThat(dataSource.getCachedAuths().getIfPresent("playerone"), nullValue());
        assertThat(dataSource.getAuth("PLAYERONE"), sameInstance(reloadedAuth));
    }

    @Test
    void shouldExposeOneOfTwoConcurrentAuthUpdates() throws Exception {
        PlayerAuth first = auth("playerone");
        PlayerAuth second = auth("playerone");
        when(source.updatePremiumUuid(any(PlayerAuth.class))).thenReturn(true);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> firstUpdate = executor.submit(() -> {
                assertTrue(start.await(5, TimeUnit.SECONDS), "worker did not start");
                dataSource.updatePremiumUuid(first);
                return null;
            });
            Future<?> secondUpdate = executor.submit(() -> {
                assertTrue(start.await(5, TimeUnit.SECONDS), "worker did not start");
                dataSource.updatePremiumUuid(second);
                return null;
            });

            start.countDown();
            firstUpdate.get(5, TimeUnit.SECONDS);
            secondUpdate.get(5, TimeUnit.SECONDS);

            assertThat(dataSource.getAuth("PlayerOne"), anyOf(sameInstance(first), sameInstance(second)));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldNotCacheLoadThatStartedBeforeAConcurrentSave() throws Exception {
        PlayerAuth oldAuth = auth("playerone");
        PlayerAuth newAuth = auth("playerone");
        CountDownLatch loadStarted = new CountDownLatch(1);
        CountDownLatch releaseLoad = new CountDownLatch(1);
        AtomicBoolean firstLoad = new AtomicBoolean(true);
        when(source.getAuth("playerone")).thenAnswer(invocation -> {
            if (firstLoad.compareAndSet(true, false)) {
                loadStarted.countDown();
                assertTrue(releaseLoad.await(5, TimeUnit.SECONDS), "load was not released");
                return oldAuth; // read from the database before the save commits
            }
            return newAuth;
        });
        when(source.saveAuth(newAuth)).thenReturn(true);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<PlayerAuth> staleLoad = executor.submit(() -> dataSource.getAuth("playerone"));
            // The load holds the key lock while it blocks in the source, so the save must wait for it.
            assertTrue(loadStarted.await(5, TimeUnit.SECONDS), "load did not start");
            Future<Boolean> save = executor.submit(() -> dataSource.saveAuth(newAuth));
            releaseLoad.countDown();
            staleLoad.get(5, TimeUnit.SECONDS);
            assertThat(save.get(5, TimeUnit.SECONDS), equalTo(true));
            assertThat(dataSource.getAuth("playerone"), sameInstance(newAuth));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldNotCacheLoadThatStartedBeforeAConcurrentReload() throws Exception {
        PlayerAuth oldAuth = auth("playerone");
        PlayerAuth newAuth = auth("playerone");
        CountDownLatch loadStarted = new CountDownLatch(1);
        CountDownLatch releaseLoad = new CountDownLatch(1);
        AtomicBoolean firstLoad = new AtomicBoolean(true);
        when(source.getAuth("playerone")).thenAnswer(invocation -> {
            if (firstLoad.compareAndSet(true, false)) {
                loadStarted.countDown();
                assertTrue(releaseLoad.await(5, TimeUnit.SECONDS), "load was not released");
                return oldAuth;
            }
            return newAuth;
        });
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<PlayerAuth> staleLoad = executor.submit(() -> dataSource.getAuth("playerone"));
            assertTrue(loadStarted.await(5, TimeUnit.SECONDS), "load did not start");
            Future<?> reload = executor.submit(() -> {
                dataSource.reload();
                return null;
            });
            releaseLoad.countDown();
            staleLoad.get(5, TimeUnit.SECONDS);
            reload.get(5, TimeUnit.SECONDS);
            assertThat(dataSource.getAuth("playerone"), sameInstance(newAuth));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldDropCachedEntriesWhenBatchFailsAfterPartialWrite() {
        when(source.getAuth("playerone")).thenReturn(auth("playerone"));
        assertThat(dataSource.getAuth("playerone"), notNullValue());
        when(source.saveAuthBatch(any())).thenReturn(false);
        assertThat(dataSource.saveAuthBatch(Arrays.asList(auth("playerone"))), equalTo(false));
        when(source.getAuth("playerone")).thenReturn(null);
        assertThat(dataSource.getAuth("playerone"), nullValue());
        verify(source, times(2)).getAuth("playerone");
    }

    @Test
    void shouldNotCacheBatchWhenDelegateFails() {
        when(source.saveAuthBatch(any())).thenReturn(false);
        PlayerAuth first = auth("playerone");

        assertThat(dataSource.saveAuthBatch(Arrays.asList(first)), equalTo(false));

        assertThat(dataSource.getCachedAuths().getIfPresent("playerone"), nullValue());
        assertThat(dataSource.cachedAuthSize(), equalTo(0L));
    }

    @Test
    void shouldInvalidateCacheForSuccessfulBatch() {
        when(source.getAuth("playerone")).thenReturn(auth("playerone"));
        dataSource.getAuth("PlayerOne");
        when(source.saveAuthBatch(any())).thenReturn(true);

        assertThat(dataSource.saveAuthBatch(Arrays.asList(auth("playerone"))), equalTo(true));

        assertThat(dataSource.getCachedAuths().getIfPresent("playerone"), nullValue());
    }

    @Test
    void shouldNotQuerySourceForKnownAbsentPassword() {
        when(source.getAuth("missing")).thenReturn(null);
        assertThat(dataSource.getAuth("missing"), nullValue());
        verify(source, times(1)).getAuth("missing");

        assertThat(dataSource.getPassword("missing"), nullValue());

        verify(source, times(0)).getPassword("missing");
    }

    @Test
    void shouldAnswerCachedStatusWithoutLoadingOnCallerThread() throws Exception {
        AtomicReference<String> lookupThread = new AtomicReference<>();
        CountDownLatch answered = new CountDownLatch(1);
        when(source.getAuth("playerone")).thenAnswer(invocation -> {
            lookupThread.set(Thread.currentThread().getName());
            answered.countDown();
            return null;
        });

        assertThat(dataSource.isAuthAvailableCached("PlayerOne"), equalTo(false));
        assertThat(answered.await(5, TimeUnit.SECONDS), equalTo(true));
        assertThat(lookupThread.get(), startsWith("AuthMe-CacheLoader-"));
    }
}
