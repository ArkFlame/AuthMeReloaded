package fr.xephi.authme.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Shared storage for short-lived, per-player state awaiting an external confirmation
 * (an emailed code or a Mojang session check). Names are matched case-insensitively and
 * expired entries are discarded lazily or by explicit eviction; there is no background thread.
 *
 * <p>Size is bounded as well: once the cap is reached, a new {@link #put} drops the
 * earliest-expiring entry (ties broken by insertion order). With the fixed TTL this is
 * also the oldest-inserted entry. Writes are serialized to make the cap exact under
 * concurrent floods; reads and expiry removals stay lock-free.</p>
 *
 * @param <V> the type of the cached value
 */
final class ExpiringPendingCache<V> {

    /** Generous default for production callers, bounded so a probe flood cannot grow without limit. */
    static final int DEFAULT_MAX_SIZE = 10_000;

    private final ConcurrentHashMap<String, ExpiringValue<V>> entries = new ConcurrentHashMap<>();
    private long insertionOrder;
    private final long ttlMillis;
    private final LongSupplier clock;
    private final int maxSize;

    ExpiringPendingCache(long ttlMillis) {
        this(ttlMillis, System::currentTimeMillis);
    }

    ExpiringPendingCache(long ttlMillis, LongSupplier clock) {
        this(ttlMillis, clock, DEFAULT_MAX_SIZE);
    }

    ExpiringPendingCache(long ttlMillis, LongSupplier clock, int maxSize) {
        if (maxSize < 1) {
            throw new IllegalArgumentException("maxSize must be at least 1");
        }
        this.ttlMillis = ttlMillis;
        this.clock = clock;
        this.maxSize = maxSize;
    }

    /**
     * Stores a value for the given player, replacing and re-timing any previous value.
     * At the size cap the earliest-expiring entry is discarded first; a replacement of an
     * existing name never evicts another player.
     *
     * @param name the player name (case-insensitive)
     * @param value the value to cache
     */
    synchronized void put(String name, V value) {
        String key = key(name);
        long expiresAt = clock.getAsLong() + ttlMillis;
        entries.put(key, new ExpiringValue<>(value, expiresAt, ++insertionOrder));
        if (entries.size() > maxSize) {
            evictOldest();
        }
    }

    /**
     * Returns the value for the given player if it exists and has not expired. An expired
     * entry is removed as part of the lookup.
     *
     * @param name the player name (case-insensitive)
     * @return the cached value, or {@code null} if absent or expired
     */
    V get(String name) {
        String key = key(name);
        ExpiringValue<V> value = entries.get(key);
        if (value == null) {
            return null;
        }
        if (clock.getAsLong() <= value.expiresAt) {
            return value.value;
        }
        entries.remove(key, value);
        return null;
    }

    /**
     * Removes and returns the value for the given player, or {@code null} if it was absent
     * or had already expired.
     *
     * @param name the player name (case-insensitive)
     * @return the cached value if it was still valid, or {@code null}
     */
    V remove(String name) {
        ExpiringValue<V> value = entries.remove(key(name));
        return value == null || clock.getAsLong() > value.expiresAt ? null : value.value;
    }

    /**
     * Removes all expired entries, returning the names of the ones that were evicted.
     *
     * @return the lowercase names of evicted entries
     */
    Collection<String> evictExpired() {
        long now = clock.getAsLong();
        Collection<String> evicted = new ArrayList<>();
        entries.entrySet().removeIf(
            entry -> now > entry.getValue().expiresAt && evicted.add(entry.getKey()));
        return evicted;
    }

    /** @return the configured maximum number of live entries */
    int maxSize() {
        return maxSize;
    }

    /** @return the current number of stored entries, expired ones included */
    int size() {
        return entries.size();
    }

    private void evictOldest() {
        Map.Entry<String, ExpiringValue<V>> oldest = null;
        for (Map.Entry<String, ExpiringValue<V>> entry : entries.entrySet()) {
            if (oldest == null || isOlder(entry.getValue(), oldest.getValue())) {
                oldest = entry;
            }
        }
        if (oldest != null) {
            entries.remove(oldest.getKey(), oldest.getValue());
        }
    }

    private static boolean isOlder(ExpiringValue<?> candidate, ExpiringValue<?> current) {
        return candidate.expiresAt < current.expiresAt
            || (candidate.expiresAt == current.expiresAt && candidate.sequence < current.sequence);
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private static final class ExpiringValue<V> {

        private final V value;
        private final long expiresAt;
        private final long sequence;

        ExpiringValue(V value, long expiresAt, long sequence) {
            this.value = value;
            this.expiresAt = expiresAt;
            this.sequence = sequence;
        }
    }
}
