package fr.xephi.authme.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Shared storage for short-lived, per-player state awaiting an external confirmation
 * (an emailed code or a Mojang session check). Names are matched case-insensitively and
 * expired entries are discarded lazily or by explicit eviction; there is no background thread.
 *
 * @param <V> the type of the cached value
 */
final class ExpiringPendingCache<V> {

    private final ConcurrentHashMap<String, ExpiringValue<V>> entries = new ConcurrentHashMap<>();
    private final long ttlMillis;
    private final LongSupplier clock;

    ExpiringPendingCache(long ttlMillis) {
        this(ttlMillis, System::currentTimeMillis);
    }

    ExpiringPendingCache(long ttlMillis, LongSupplier clock) {
        this.ttlMillis = ttlMillis;
        this.clock = clock;
    }

    /**
     * Stores a value for the given player, replacing and re-timing any previous value.
     *
     * @param name the player name (case-insensitive)
     * @param value the value to cache
     */
    void put(String name, V value) {
        entries.put(key(name), new ExpiringValue<>(value, clock.getAsLong() + ttlMillis));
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

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private static final class ExpiringValue<V> {

        private final V value;
        private final long expiresAt;

        ExpiringValue(V value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }
    }
}
