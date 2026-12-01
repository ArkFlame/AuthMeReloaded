package fr.xephi.authme.util.expiring;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Keeps a count per key which expires after a configurable amount of time.
 * <p>
 * Once the expiration of an entry has been reached, the counter resets
 * to 0. The counter returns 0 rather than {@code null} for any given key.
 *
 * @param <K> the type of the key
 */
public class TimedCounter<K> extends ExpiringMap<K, Integer> {

    /**
     * Constructor.
     *
     * @param duration the duration of time after which entries expire
     * @param unit the time unit in which {@code duration} is expressed
     */
    public TimedCounter(long duration, TimeUnit unit) {
        super(duration, unit);
    }

    /** Package-private so tests can drive time without sleeping. */
    TimedCounter(long duration, TimeUnit unit, LongSupplier clock) {
        super(duration, unit, clock);
    }

    @Override
    public Integer get(K key) {
        Integer value = super.get(key);
        return value == null ? 0 : value;
    }

    /**
     * Increments the value stored for the provided key atomically.
     *
     * @param key the key to increment the counter for
     */
    public void increment(K key) {
        long currentTime = now();
        getEntries().compute(key, (k, existing) -> {
            int current = (existing == null || isExpired(existing.getExpiration(), currentTime)) ? 0 : existing.getValue();
            return new ExpiringEntry<>(current + 1, currentTime + getExpirationMillis());
        });
    }

    /**
     * Decrements the value stored for the provided key atomically.
     * This method will NOT update the expiration. Expired entries are removed instead of
     * being decremented.
     *
     * @param key the key to decrement the counter for
     */
    public void decrement(K key) {
        long currentTime = now();
        getEntries().compute(key, (k, existing) -> {
            if (existing == null || isExpired(existing.getExpiration(), currentTime) || existing.getValue() <= 0) {
                return null;
            }
            return new ExpiringEntry<>(existing.getValue() - 1, existing.getExpiration());
        });
    }

    /**
     * Calculates the total of all non-expired entries in this counter.
     *
     * @return the total of all valid entries
     */
    public int total() {
        long currentTime = now();
        int result = 0;
        for (ExpiringEntry<Integer> entry : getEntries().values()) {
            if (!isExpired(entry.getExpiration(), currentTime)) {
                result += entry.getValue();
            }
        }
        return result;
    }
}
