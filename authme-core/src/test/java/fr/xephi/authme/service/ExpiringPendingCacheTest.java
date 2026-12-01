package fr.xephi.authme.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Test for {@link ExpiringPendingCache}. A huge TTL means "never expires" and a negative one
 * "already expired"; bounded cases use an injected clock so no test depends on wall time.
 */
class ExpiringPendingCacheTest {

    private static final long VALID = 3_600_000L;
    private static final long EXPIRED = -1_000L;

    @Test
    void shouldMatchNamesCaseInsensitively() {
        ExpiringPendingCache<String> cache = new ExpiringPendingCache<>(VALID);

        cache.put("Bobby", "code");

        assertThat(cache.get("bOBBY"), equalTo("code"));
        assertThat(cache.remove("BOBBY"), equalTo("code"));
        assertThat(cache.get("bobby"), nullValue());
    }

    @Test
    void shouldNotReturnExpiredValues() {
        ExpiringPendingCache<String> cache = new ExpiringPendingCache<>(EXPIRED);

        cache.put("bobby", "code");

        assertThat(cache.get("bobby"), nullValue());
        cache.put("bobby", "code");
        assertThat(cache.remove("bobby"), nullValue());
    }

    @Test
    void shouldEvictOnlyExpiredEntries() {
        ExpiringPendingCache<String> expired = new ExpiringPendingCache<>(EXPIRED);
        expired.put("Old", "x");
        ExpiringPendingCache<String> valid = new ExpiringPendingCache<>(VALID);
        valid.put("new", "y");

        Collection<String> evicted = expired.evictExpired();

        assertThat(evicted, contains("old"));
        assertThat(expired.evictExpired(), empty());
        assertThat(valid.evictExpired(), empty());
        assertThat(valid.get("new"), equalTo("y"));
    }

    @Test
    void shouldExpireAtInjectedClockWithoutSleeping() {
        AtomicLong now = new AtomicLong(1_000L);
        ExpiringPendingCache<String> cache = new ExpiringPendingCache<>(100L, now::get);
        cache.put("Bobby", "code");

        now.set(1_100L);
        assertThat(cache.get("bobby"), equalTo("code"));
        now.set(1_101L);
        assertThat(cache.get("bobby"), nullValue());

        cache.put("Bobby", "second");
        now.set(1_202L);
        assertThat(cache.evictExpired(), contains("bobby"));
        assertThat(cache.remove("BOBBY"), nullValue());
    }

    @Test
    void shouldBoundSizeByDroppingOneEntry() {
        AtomicLong now = new AtomicLong(1_000L);
        ExpiringPendingCache<String> cache = new ExpiringPendingCache<>(100L, now::get, 2);

        cache.put("first", "1");
        now.set(1_010L);
        cache.put("second", "2");
        cache.put("third", "3");

        assertThat(cache.maxSize(), is(2));
        assertThat(cache.size(), is(2));
        assertThat(cache.get("third"), equalTo("3"));
        int survivors = (cache.get("first") == null ? 0 : 1) + (cache.get("second") == null ? 0 : 1);
        assertThat(survivors, is(1));
    }

    @Test
    void shouldReTimeReplacedEntryWithoutEvictingAnotherPlayer() {
        AtomicLong now = new AtomicLong(1_000L);
        ExpiringPendingCache<String> cache = new ExpiringPendingCache<>(100L, now::get, 2);
        cache.put("first", "1");
        cache.put("second", "2");

        now.set(1_050L);
        cache.put("first", "updated");
        assertThat(cache.size(), is(2));
        assertThat(cache.get("first"), equalTo("updated"));
        assertThat(cache.get("second"), equalTo("2"));

        cache.put("third", "3");

        assertThat(cache.size(), is(2));
        assertThat(cache.get("third"), equalTo("3"));
        String keptFirst = cache.get("first");
        String keptSecond = cache.get("second");
        assertThat(keptFirst == null ? keptSecond : keptFirst, is(notNullValue()));
    }

    @Test
    void shouldKeepOnlyLiveEntriesUnderFloodAtDefaultCap() {
        ExpiringPendingCache<String> cache = new ExpiringPendingCache<>(VALID);
        int puts = ExpiringPendingCache.DEFAULT_MAX_SIZE * 2;

        for (int i = 0; i < puts; ++i) {
            cache.put("player-" + i, "v" + i);
        }

        assertThat(cache.size(), is(ExpiringPendingCache.DEFAULT_MAX_SIZE));
        assertThat(cache.maxSize(), is(ExpiringPendingCache.DEFAULT_MAX_SIZE));
        assertThat(cache.get("player-" + (puts - 1)), equalTo("v" + (puts - 1)));
        for (int i = 0; i < puts; ++i) {
            String value = cache.get("player-" + i);
            if (value != null) {
                assertThat(value, equalTo("v" + i));
            }
        }
    }

    @Test
    void shouldKeepTtlSemanticsWhenBounded() {
        AtomicLong now = new AtomicLong(1_000L);
        ExpiringPendingCache<String> cache = new ExpiringPendingCache<>(100L, now::get, 2);
        cache.put("old", "x");

        now.set(1_101L);
        cache.put("fresh", "y");
        cache.put("newest", "z");

        assertThat(cache.size(), lessThanOrEqualTo(2));
        assertThat(cache.get("old"), nullValue());
        assertThat(cache.get("newest"), equalTo("z"));
        now.set(1_202L);
        assertThat(cache.get("fresh"), nullValue());
        assertThat(cache.get("newest"), nullValue());
        assertThat(cache.size(), is(0));
    }

    @Test
    void shouldStayBoundedUnderConcurrentPutsAndGets() throws Exception {
        int threads = 4;
        int perThread = 250;
        ExpiringPendingCache<String> cache = new ExpiringPendingCache<>(VALID, System::currentTimeMillis, 64);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>(threads);
        try {
            for (int t = 0; t < threads; ++t) {
                int id = t;
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < perThread; ++i) {
                        String name = "player-" + id + "-" + i;
                        cache.put(name, name);
                        cache.get(name);
                        cache.get("player-" + id + "-" + (i / 2));
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(cache.size(), greaterThan(0));
        assertThat(cache.size(), lessThanOrEqualTo(cache.maxSize()));
        for (int id = 0; id < threads; ++id) {
            for (int i = 0; i < perThread; ++i) {
                String name = "player-" + id + "-" + i;
                String value = cache.get(name);
                if (value != null) {
                    assertThat(value, equalTo(name));
                }
            }
        }
    }

    @Test
    void shouldRejectNonPositiveMaxSize() {
        assertThrows(IllegalArgumentException.class, () -> new ExpiringPendingCache<>(VALID, () -> 0L, 0));
    }
}
