package fr.xephi.authme.datasource;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.security.crypts.HashedPassword;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.Mockito.mock;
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
    void shouldCloseOnlyOnce() {
        DataSource source = mock(DataSource.class);
        CacheDataSource dataSource = new CacheDataSource(source, mock(PlayerCache.class));

        dataSource.closeConnection();
        dataSource.closeConnection();

        verify(source, times(1)).closeConnection();
    }

    private static PlayerAuth auth(String name) {
        return PlayerAuth.builder()
            .name(name)
            .realName(name)
            .password(new HashedPassword("hash", "salt"))
            .build();
    }
}
