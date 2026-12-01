package fr.xephi.authme.util.expiring;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

/**
 * Test for {@link ExpiringMap}.
 */
class ExpiringMapTest {

    private final AtomicLong time = new AtomicLong(1_000_000L);
    private final LongSupplier clock = time::get;

    @Test
    void shouldAddAndRetrieveEntries() {
        ExpiringMap<String, Double> map = new ExpiringMap<>(3, TimeUnit.MINUTES, clock);
        map.put("three", 3.0);
        map.put("treefiddy", 3.50);
        assertThat(map.get("three"), equalTo(3.0));
        assertThat(map.get("treefiddy"), equalTo(3.50));
    }

    @Test
    void shouldRemoveEntry() {
        ExpiringMap<String, Boolean> map = new ExpiringMap<>(1, TimeUnit.HOURS, clock);
        map.put("hi", true);
        map.put("ha", false);
        Boolean removed = map.remove("ha");
        assertThat(removed, equalTo(false));
        assertThat(map.remove("ha"), nullValue());
        assertThat(map.get("ha"), nullValue());
        assertThat(map.get("hi"), equalTo(true));
    }

    @Test
    void shouldUpdateExpirationAndSupportNegativeValues() {
        ExpiringMap<Integer, Integer> map = new ExpiringMap<>(2, TimeUnit.DAYS, clock);
        map.put(2, 4);
        map.put(3, 9);
        map.setExpiration(-100, TimeUnit.MILLISECONDS);
        map.put(5, 25);
        assertThat(map.get(2), equalTo(4));
        assertThat(map.get(3), equalTo(9));
        assertThat(map.get(5), nullValue());
    }

    @Test
    void shouldCleanUpExpiredEntries() {
        ExpiringMap<Integer, Integer> map = new ExpiringMap<>(200, TimeUnit.MILLISECONDS, clock);
        map.put(144, 12);
        map.put(121, 11);
        map.put(81, 9);
        map.setExpiration(900, TimeUnit.MILLISECONDS);
        map.put(64, 8);
        map.put(25, 5);
        time.set(1_000_300L);
        map.removeExpiredEntries();
        Map<Integer, ?> internalMap = map.getEntries();
        assertThat(internalMap.keySet(), containsInAnyOrder(64, 25));
    }

    @Test
    void shouldReturnIfIsEmpty() {
        ExpiringMap<String, String> map = new ExpiringMap<>(-8, TimeUnit.SECONDS, clock);
        assertThat(map.isEmpty(), equalTo(true));
        map.put("hoi", "Welt");
        assertThat(map.isEmpty(), equalTo(false));
        map.removeExpiredEntries();
        assertThat(map.isEmpty(), equalTo(true));
    }

    @Test
    void shouldExpireImmediatelyWithZeroDuration() {
        ExpiringMap<String, String> map = new ExpiringMap<>(0, TimeUnit.MILLISECONDS, clock);
        map.put("key", "value");
        assertThat(map.get("key"), nullValue());
        assertThat(map.remove("key"), nullValue());
    }

    @Test
    void shouldDropExpiredEntryOnGet() {
        ExpiringMap<String, String> map = new ExpiringMap<>(10, TimeUnit.MILLISECONDS, clock);
        map.put("key", "value");
        time.addAndGet(10);
        assertThat(map.get("key"), nullValue());
        assertThat(map.getEntries().isEmpty(), equalTo(true));
    }
}
