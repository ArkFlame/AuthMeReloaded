package fr.xephi.authme.data.auth;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import javax.inject.Inject;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;

/**
 * Used to manage player's Authenticated status with a bounded concurrent cache and a shared read-only view.
 */
public class PlayerCache {

    /** Upper bound for authenticated players; a normal server never approaches this. */
    static final int MAX_CACHED_PLAYERS = 10_000;

    private final Cache<String, PlayerAuth> cache;
    // One wrapper for the lifetime of the cache rather than a new one (or a full copy) per getCache() call.
    private final Map<String, PlayerAuth> readOnlyCache;

    @Inject
    PlayerCache() {
        this(MAX_CACHED_PLAYERS);
    }

    /** Package-private to allow deterministic eviction tests with a small bound. */
    PlayerCache(int maxSize) {
        cache = CacheBuilder.newBuilder().maximumSize(maxSize).build();
        readOnlyCache = Collections.unmodifiableMap(cache.asMap());
    }

    /**
     * Adds the given auth object to the player cache (for the name defined in the PlayerAuth).
     *
     * @param auth the player auth object to save
     */
    public void updatePlayer(PlayerAuth auth) {
        cache.put(key(auth.getNickname()), auth);
    }

    /**
     * Replaces the auth object of a player already in the cache, without adding a player who is not.
     *
     * @param auth the player auth object to save
     */
    public void updatePlayerIfPresent(PlayerAuth auth) {
        // replace(K, V) only replaces an existing entry and avoids a capturing lambda.
        cache.asMap().replace(key(auth.getNickname()), auth);
    }

    /**
     * Removes a player from the player cache.
     *
     * @param user name of the player to remove
     */
    public void removePlayer(String user) {
        cache.invalidate(key(user));
    }

    /**
     * Atomically removes the player unless the entry was replaced by another auth instance. Absent entries
     * count as removable. Identity, not equals, decides ownership: a newer connection is never dropped.
     *
     * @param user name of the player
     * @param expected the auth instance this caller wrote
     * @return true if the entry was removed or absent (the caller may undo its state), false if another
     *         instance owns it
     */
    public boolean removePlayerIfNotReplaced(String user, PlayerAuth expected) {
        boolean[] ownedOrAbsent = {true};
        cache.asMap().compute(key(user), (k, current) -> {
            if (current != null && current != expected) {
                ownedOrAbsent[0] = false;
                return current;
            }
            return null;
        });
        return ownedOrAbsent[0];
    }

    /**
     * Get whether a player is authenticated (i.e. whether he is present in the player cache).
     *
     * @param user player's name
     *
     * @return true if player is logged in, false otherwise.
     */
    public boolean isAuthenticated(String user) {
        return cache.getIfPresent(key(user)) != null;
    }

    /**
     * Returns the PlayerAuth associated with the given user, if available.
     *
     * @param user name of the player
     *
     * @return the associated auth object, or null if not available
     */
    public PlayerAuth getAuth(String user) {
        return cache.getIfPresent(key(user));
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * @return number of logged in players
     */
    public int getLogged() {
        return (int) cache.size();
    }

    /**
     * Returns the player cache data as a read-only view.
     *
     * @return all player auths inside the player cache
     */
    public Map<String, PlayerAuth> getCache() {
        return readOnlyCache;
    }

}
