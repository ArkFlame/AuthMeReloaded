package fr.xephi.authme.service;

import io.papermc.paper.connection.PlayerConnection;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reserves a player name while its connection is still being established, before the play state.
 */
public class PendingConnectionRegistry {

    /** Upper bound of expired claims dropped per join, so a login never sweeps the whole map. */
    static final int MAX_PRUNED_PER_CLAIM = 16;

    private final Map<String, Claim> claims = new ConcurrentHashMap<>();

    public boolean tryClaim(String name, PlayerConnection connection, long ttlMillis) {
        String connectionKey = connectionKey(connection);
        long now = System.currentTimeMillis();
        // Drop a bounded number of timed-out claims so a connection that never closed cannot retain its
        // PlayerConnection, without turning every join into a full sweep of the map.
        pruneExpiredClaims(now);
        long expiresAt = now + ttlMillis;
        Claim claim = claims.compute(normalize(name), (ignored, existing) -> {
            if (existing == null || existing.isStale() || existing.connectionKey.equals(connectionKey)) {
                return new Claim(connectionKey, connection, expiresAt);
            }
            return existing;
        });
        return claim.connectionKey.equals(connectionKey);
    }

    /** Number of retained claims; used to verify that expired claims are pruned. */
    int claimCount() {
        return claims.size();
    }

    public boolean holdsClaim(String name, PlayerConnection connection) {
        Claim claim = claims.get(normalize(name));
        return claim != null && !claim.isStale() && claim.connectionKey.equals(connectionKey(connection));
    }

    public boolean isClaimedByOtherConnection(String name, PlayerConnection connection) {
        Claim claim = claims.get(normalize(name));
        return claim != null && !claim.isStale() && !claim.connectionKey.equals(connectionKey(connection));
    }

    public void release(String name) {
        claims.remove(normalize(name));
    }

    // A refused duplicate connection closes too, so releasing by name alone would hand it the name
    public void releaseIfStale(String name) {
        claims.computeIfPresent(normalize(name), (ignored, claim) -> claim.isStale() ? null : claim);
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private void pruneExpiredClaims(long now) {
        int pruned = 0;
        for (Map.Entry<String, Claim> entry : claims.entrySet()) {
            if (entry.getValue().isExpired(now) && claims.remove(entry.getKey(), entry.getValue())
                && ++pruned >= MAX_PRUNED_PER_CLAIM) {
                return;
            }
        }
    }

    // The ephemeral port makes this unique per connection and unchanged across the phase switch. A missing
    // address falls back to the connection identity, so two such connections are never treated as one.
    private static String connectionKey(PlayerConnection connection) {
        Object address = connection.getAddress();
        return address != null ? address.toString() : "connection@" + System.identityHashCode(connection);
    }

    private static final class Claim {

        private final String connectionKey;
        private final PlayerConnection connection;
        private final long expiresAt;

        Claim(String connectionKey, PlayerConnection connection, long expiresAt) {
            this.connectionKey = connectionKey;
            this.connection = connection;
            this.expiresAt = expiresAt;
        }

        boolean isStale() {
            return !connection.isConnected() || isExpired(System.currentTimeMillis());
        }

        boolean isExpired(long now) {
            return now > expiresAt;
        }
    }
}
