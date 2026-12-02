package fr.xephi.authme.datasource;

import com.google.common.util.concurrent.ListeningExecutorService;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static fr.xephi.authme.TestHelper.auth;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for closing {@link CacheDataSource} while Guava may still refresh an entry.
 */
class CacheDataSourceCloseTest {

    @Test
    void shouldReloadSynchronouslyAfterClose() {
        DataSource source = mock(DataSource.class);
        PlayerAuth auth = auth("playerone");
        AtomicReference<Thread> loadThread = new AtomicReference<>();
        AtomicInteger loads = new AtomicInteger();
        when(source.getAuth("playerone")).thenAnswer(invocation -> {
            loadThread.set(Thread.currentThread());
            loads.incrementAndGet();
            return auth;
        });
        CacheDataSource dataSource = new CacheDataSource(source, mock(PlayerCache.class));
        dataSource.closeConnection();

        // Seed the entry without using the shut-down executor, then force the reload path.
        dataSource.getCachedAuths().put("playerone", Optional.of(auth));
        dataSource.getCachedAuths().refresh("playerone");

        assertThat(loads.get(), is(1));
        assertThat(loadThread.get(), sameInstance(Thread.currentThread()));
        assertThat(dataSource.getCachedAuths().getUnchecked("playerone").orElse(null), sameInstance(auth));
    }

    @Test
    void shouldForceStopReloadsAndCloseSourceOnlyAfterwards() throws InterruptedException {
        // given: reloads do not finish within the close timeout, even after being interrupted
        ListeningExecutorService executor = mock(ListeningExecutorService.class);
        when(executor.awaitTermination(anyLong(), any(TimeUnit.class))).thenReturn(false);
        DataSource source = mock(DataSource.class);
        CacheDataSource dataSource = new CacheDataSource(source, mock(PlayerCache.class), executor, 1L);
        // when
        dataSource.closeConnection();
        // then: stopped before the source is closed, and the source is closed exactly after the reloads
        InOrder inOrder = inOrder(executor, source);
        inOrder.verify(executor).shutdown();
        inOrder.verify(executor).awaitTermination(1L, TimeUnit.SECONDS);
        inOrder.verify(executor).shutdownNow();
        inOrder.verify(executor).awaitTermination(1L, TimeUnit.SECONDS);
        inOrder.verify(source).closeConnection();
    }

    @Test
    void shouldNotForceStopReloadsThatFinishInTime() throws InterruptedException {
        // given
        ListeningExecutorService executor = mock(ListeningExecutorService.class);
        when(executor.awaitTermination(anyLong(), any(TimeUnit.class))).thenReturn(true);
        DataSource source = mock(DataSource.class);
        CacheDataSource dataSource = new CacheDataSource(source, mock(PlayerCache.class), executor, 1L);
        // when
        dataSource.closeConnection();
        // then
        verify(executor, never()).shutdownNow();
        verify(source).closeConnection();
    }

    @Test
    void shouldCloseOnlyOnce() {
        DataSource source = mock(DataSource.class);
        CacheDataSource dataSource = new CacheDataSource(source, mock(PlayerCache.class));

        dataSource.closeConnection();
        dataSource.closeConnection();

        verify(source, times(1)).closeConnection();
    }
}
