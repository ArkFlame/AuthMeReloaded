package fr.xephi.authme.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Shared storage for short-lived, per-player state awaiting an external confirmation
 * (an emailed code or a Mojang session check). Names are matched case-insensitively and
 * expired entries are discarded lazily or by explicit eviction; there is no background thread.
 *
 * <p>Size is bounded as well: once the cap is reached, a new {@link #put} drops one other
 * entry. The victim is arbitrary rather than strictly the oldest, which keeps eviction
 * O(1) so a handshake flood cannot trigger an O(n) scan per insert. The cap is the guard;
 * TTL semantics are unchanged. Writes are serialized to make the cap exact under
 * concurrent floods; reads and expiry removals stay lock-free.</p>
 *
 * @param <V> the type of the cached value
 */
final class ExpiringPendingCache<V> {

    /** Generous default for production callers, bounded so a probe flood cannot grow without limit. */
    static final int DEFAULT_MAX_SIZE = 10_000;

    private final ConcurrentHashMap<String, ExpiringValue<V>> entries = new ConcurrentHashMap<>();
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
     * At the size cap one other entry is discarded (the newly stored one is kept); a
     * replacement of an existing name never evicts another player.
     *
     * @param name the player name (case-insensitive)
     * @param value the value to cache
     */
    synchronized void put(String name, V value) {
        String key = key(name);
        long expiresAt = clock.getAsLong() + ttlMillis;
        entries.put(key, new ExpiringValue<>(value, expiresAt));
        if (entries.size() > maxSize) {
            evictOne(key);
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
        Collection<String> evicted = null;
        Iterator<Map.Entry<String, ExpiringValue<V>>> iterator = entries.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, ExpiringValue<V>> entry = iterator.next();
            if (now > entry.getValue().expiresAt) {
                if (evicted == null) {
                    evicted = new ArrayList<>();
                }
                evicted.add(entry.getKey());
                iterator.remove();
            }
        }
        return evicted == null ? Collections.emptyList() : evicted;
    }

    /** @return the configured maximum number of live entries */
    int maxSize() {
        return maxSize;
    }

    /** @return the current number of stored entries, expired ones included */
    int size() {
        return entries.size();
    }

    /**
     * Removes the first entry that is not {@code keepKey}. A {@link ConcurrentHashMap}
     * iterator visits the first non-empty bucket immediately, so this is O(1) in practice
     * and never scans the whole map.
     */
    private void evictOne(String keepKey) {
        for (Map.Entry<String, ExpiringValue<V>> entry : entries.entrySet()) {
            String key = entry.getKey();
            if (!key.equals(keepKey) && entries.remove(key, entry.getValue())) {
                return;
            }
        }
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
