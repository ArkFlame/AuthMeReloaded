package fr.xephi.authme.datasource;

import com.google.common.cache.ForwardingLoadingCache;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.ForwardingConcurrentMap;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.security.crypts.HashedPassword;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests that all write paths of {@link CacheDataSource} keep the cache consistent with the
 * underlying data source, including with mixed-case player names and failed writes.
 */
class CacheDataSourceConsistencyTest {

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
    void shouldInvalidateEntryWhenUpdatePasswordFails() {
        PlayerAuth changed = auth("playerone");
        seedCache(changed);

        when(source.updatePassword(eq("playerone"), any(HashedPassword.class))).thenReturn(false);
        boolean result = dataSource.updatePassword("PlayerOne", new HashedPassword("hash", "salt"));

        assertThat(result, is(false));
        assertCacheInvalidated();
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(changed));
        verify(source, times(2)).getAuth("playerone");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReloadAfterUpdateSessionOnlyForForeignInstance(boolean sameInstance) {
        PlayerAuth stored = auth("playerone");
        when(source.getAuth("playerone")).thenReturn(stored);
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(stored));
        PlayerAuth written = sameInstance ? stored : auth("playerone");
        when(source.updateSession(written)).thenReturn(true);

        assertThat(dataSource.updateSession(written), is(true));
        // The entry is dropped (not eagerly refreshed): nothing is loaded until the next read
        verify(source, times(1)).getAuth("playerone");
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(stored));

        verify(source, times(sameInstance ? 1 : 2)).getAuth("playerone");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReloadAfterUpdateQuitLocOnlyForForeignInstance(boolean sameInstance) {
        PlayerAuth stored = auth("playerone");
        when(source.getAuth("playerone")).thenReturn(stored);
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(stored));
        PlayerAuth written = sameInstance ? stored : auth("playerone");
        when(source.updateQuitLoc(written)).thenReturn(true);

        assertThat(dataSource.updateQuitLoc(written), is(true));
        verify(source, times(1)).getAuth("playerone");
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(stored));

        verify(source, times(sameInstance ? 1 : 2)).getAuth("playerone");
    }

    @Test
    void shouldBatchQuitInOneDelegateCallAndDropStaleCacheEntry() {
        PlayerAuth stored = auth("playerone");
        seedExact(stored);
        PlayerAuth written = auth("playerone");
        when(source.updateOnQuit(written)).thenReturn(true);

        assertThat(dataSource.updateOnQuit(written), is(true));

        verify(source, times(1)).updateOnQuit(written);
        verify(source, never()).updateSession(any(PlayerAuth.class));
        verify(source, never()).updateQuitLoc(any(PlayerAuth.class));
        verify(source, never()).setUnlogged(anyString());
        verify(source, never()).revokeSession(anyString());
        assertCacheInvalidated();
        verify(source, times(1)).getAuth("playerone");
    }

    @Test
    void shouldKeepCachedInstanceOnQuitWhenTheSameInstanceWasWritten() {
        PlayerAuth stored = auth("playerone");
        seedExact(stored);
        when(source.updateOnQuit(stored)).thenReturn(true);

        assertThat(dataSource.updateOnQuit(stored), is(true));

        verify(source, times(1)).updateOnQuit(stored);
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(stored));
        verify(source, times(1)).getAuth("playerone");
    }

    @Test
    void shouldInvalidateCacheWhenTheQuitWriteFails() {
        seedCache();
        PlayerAuth written = auth("playerone");
        when(source.updateOnQuit(written)).thenReturn(false);

        assertThat(dataSource.updateOnQuit(written), is(false));

        verify(source, times(1)).updateOnQuit(written);
        assertCacheInvalidated();
    }

    @Test
    void shouldKeepEntryReloadedDuringTheQuitWrite() {
        PlayerAuth stored = auth("playerone");
        seedExact(stored);
        PlayerAuth written = auth("playerone");
        PlayerAuth reloaded = auth("playerone");
        // A concurrent loader repopulates the entry after the pre-write snapshot was taken but before
        // the conditional removal runs. Its value was fetched after the write, so it must survive.
        doAnswer(invocation -> {
            dataSource.getCachedAuths().put("playerone", Optional.of(reloaded));
            return true;
        }).when(source).updateOnQuit(written);

        assertThat(dataSource.updateOnQuit(written), is(true));

        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(reloaded));
        // No loader was triggered by the conditional removal or by the subsequent read.
        verify(source, times(1)).getAuth("playerone");
    }

    /**
     * Deterministic form of the get-then-invalidate race: a loader replacement lands in the window
     * where the cached entry is consulted for the conditional removal. The replacement must survive.
     */
    @Test
    void shouldKeepEntryReplacedByLoaderDuringConditionalRemoval() throws Exception {
        PlayerAuth stored = auth("playerone");
        seedExact(stored);
        PlayerAuth written = auth("playerone");
        PlayerAuth reloaded = auth("playerone");
        when(source.updateOnQuit(written)).thenReturn(true);

        LoadingCache<String, Optional<PlayerAuth>> realCache = dataSource.getCachedAuths();
        AtomicBoolean replaced = new AtomicBoolean();
        LoadingCache<String, Optional<PlayerAuth>> racingCache =
            new ForwardingLoadingCache<String, Optional<PlayerAuth>>() {
                @Override
                protected LoadingCache<String, Optional<PlayerAuth>> delegate() {
                    return realCache;
                }

                @Override
                public ConcurrentMap<String, Optional<PlayerAuth>> asMap() {
                    return new ForwardingConcurrentMap<String, Optional<PlayerAuth>>() {
                        @Override
                        protected ConcurrentMap<String, Optional<PlayerAuth>> delegate() {
                            return realCache.asMap();
                        }

                        private void replaceEntry() {
                            if (replaced.compareAndSet(false, true)) {
                                realCache.put("playerone", Optional.of(reloaded));
                            }
                        }

                        @Override
                        public Optional<PlayerAuth> get(Object key) {
                            Optional<PlayerAuth> value = super.get(key);
                            replaceEntry();
                            return value;
                        }

                        @Override
                        public Optional<PlayerAuth> computeIfPresent(String key,
                                BiFunction<? super String, ? super Optional<PlayerAuth>,
                                    ? extends Optional<PlayerAuth>> remappingFunction) {
                            replaceEntry();
                            return super.computeIfPresent(key, remappingFunction);
                        }
                    };
                }
            };
        Field field = CacheDataSource.class.getDeclaredField("cachedAuths");
        field.setAccessible(true);
        field.set(dataSource, racingCache);

        assertThat(dataSource.updateOnQuit(written), is(true));
        assertThat(replaced.get(), is(true));
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(reloaded));
        verify(source, times(1)).getAuth("playerone");
    }

    @Test
    void shouldNotResurrectAPlayerRemovedDuringTheQuitWrite() {
        PlayerAuth stored = auth("playerone");
        seedExact(stored);
        PlayerAuth written = auth("playerone");
        doAnswer(invocation -> {
            dataSource.invalidateCache("PlayerOne");
            return true;
        }).when(source).updateOnQuit(written);

        assertThat(dataSource.updateOnQuit(written), is(true));

        assertCacheInvalidated();
        verify(source, times(1)).getAuth("playerone");
    }

    @Test
    void shouldLeaveSessionFlagsAloneForSessionEnabledUpdates() {
        PlayerAuth written = auth("playerone");
        when(source.updateSession(written)).thenReturn(true);

        assertThat(dataSource.updateSession(written), is(true));

        verify(source).updateSession(written);
        verify(source, never()).setUnlogged(anyString());
        verify(source, never()).revokeSession(anyString());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldInvalidateEntryOnRemoveAuthRegardlessOfOutcome(boolean success) {
        seedCache();

        when(source.removeAuth("playerone")).thenReturn(success);

        assertThat(dataSource.removeAuth("PlayerOne"), is(success));
        assertCacheInvalidated();
    }

    @Test
    void shouldCachePremiumUuidUnderNormalizedKey() {
        PlayerAuth auth = auth("PlayerOne");
        when(source.updatePremiumUuid(auth)).thenReturn(true);

        assertThat(dataSource.updatePremiumUuid(auth), is(true));

        assertThat(dataSource.getCachedAuths().getIfPresent("playerone"), notNullValue());
        assertThat(dataSource.getCachedAuths().getIfPresent("PlayerOne"), nullValue());
    }

    @Test
    void shouldInvalidateNormalizedNamesOnPurgeAndExplicitInvalidation() {
        seedCache();
        dataSource.purgeRecords(Collections.singletonList("PlayerOne"));
        assertCacheInvalidated();

        seedCache();
        dataSource.invalidateCache("PlayerOne");
        assertCacheInvalidated();
    }

    @Test
    void shouldServeTheNewRecordImmediatelyAfterASuccessfulPasswordChange() {
        PlayerAuth changed = auth("playerone");
        seedCache(changed);
        when(source.updatePassword(eq("playerone"), any(HashedPassword.class))).thenReturn(true);

        dataSource.updatePassword("PlayerOne", new HashedPassword("newhash", "salt"));

        // a pending background reload must not keep serving the previous password hash
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(changed));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldDropCachedEntryAfterEmailOrRealNameUpdate(boolean updateEmail) {
        seedCache();
        if (updateEmail) {
            when(source.updateEmail(any(PlayerAuth.class))).thenReturn(true);
            assertThat(dataSource.updateEmail(auth("playerone")), is(true));
        } else {
            when(source.updateRealName(any(String.class), any(String.class))).thenReturn(true);
            assertThat(dataSource.updateRealName("PlayerOne", "PlayerOne"), is(true));
        }
        // A background refresh would keep serving the old value until it finishes
        assertCacheInvalidated();
    }

    /** Seeds the cache with the exact instance supplied, so identity assertions are meaningful. */
    private void seedExact(PlayerAuth stored) {
        when(source.getAuth("playerone")).thenReturn(stored);
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(stored));
    }

    /**
     * Seeds the cache with a stored auth for "playerone" fetched via "PlayerOne" and asserts it was cached.
     * Extra arguments are returned by subsequent lookups of the same key.
     */
    private void seedCache(PlayerAuth... subsequentLookups) {
        PlayerAuth stored = auth("playerone");
        when(source.getAuth("playerone")).thenReturn(stored, subsequentLookups);
        assertThat(dataSource.getAuth("PlayerOne"), sameInstance(stored));
    }

    private void assertCacheInvalidated() {
        assertThat(dataSource.getCachedAuths().getIfPresent("playerone"), nullValue());
    }

    private static PlayerAuth auth(String name) {
        return PlayerAuth.builder()
            .name(name)
            .realName(name)
            .password(new HashedPassword("hash", "salt"))
            .build();
    }
}
