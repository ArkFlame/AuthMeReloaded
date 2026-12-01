package fr.xephi.authme.util.expiring;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link TimedCounter}.
 */
class TimedCounterTest {

    private final AtomicLong time = new AtomicLong(1_000_000L);
    private final LongSupplier clock = time::get;

    @Test
    void shouldReturnZeroForAnyKey() {
        TimedCounter<Double> counter = new TimedCounter<>(1, TimeUnit.DAYS, clock);
        assertThat(counter.get(2.0), equalTo(0));
        assertThat(counter.get(-3.14159), equalTo(0));
    }

    @Test
    void shouldIncrementAndDecrementCount() {
        TimedCounter<String> counter = new TimedCounter<>(10, TimeUnit.MINUTES, clock);
        counter.put("moto", 12);
        counter.increment("hello");
        counter.increment("moto");
        assertThat(counter.get("hello"), equalTo(1));
        assertThat(counter.get("moto"), equalTo(13));
        counter = new TimedCounter<>(10, TimeUnit.MINUTES, clock);
        counter.put("moto", 12);
        counter.decrement("hello");
        counter.decrement("moto");
        assertThat(counter.get("hello"), equalTo(0));
        assertThat(counter.get("moto"), equalTo(11));
    }

    @Test
    void shouldSumUpEntries() {
        TimedCounter<String> counter = new TimedCounter<>(90, TimeUnit.SECONDS, clock);
        counter.getEntries().put("expired", new ExpiringMap.ExpiringEntry<>(800, 0));
        counter.getEntries().put("expired2", new ExpiringMap.ExpiringEntry<>(24, time.get() - 100));
        counter.put("other", 10);
        counter.put("Another", 4);
        int totals = counter.total();
        assertThat(totals, equalTo(14));
    }

    @Test
    void shouldRemoveExpiredEntryOnDecrement() {
        TimedCounter<String> counter = new TimedCounter<>(10, TimeUnit.MILLISECONDS, clock);
        counter.put("key", 5);
        time.addAndGet(10);
        counter.decrement("key");
        assertThat(counter.get("key"), equalTo(0));
        assertThat(counter.getEntries().isEmpty(), equalTo(true));
    }
}
