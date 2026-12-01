package fr.xephi.authme.service;

import io.papermc.paper.connection.PlayerConnection;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reserves a player name while its connection is still being established, before the play state.
 */
public class PendingConnectionRegistry {

    private final Map<String, Claim> claims = new ConcurrentHashMap<>();

    public boolean tryClaim(String name, PlayerConnection connection, long ttlMillis) {
        String connectionKey = connectionKey(connection);
        long now = System.currentTimeMillis();
        // Drop timed-out claims so a connection that never closed cannot retain its PlayerConnection.
        claims.forEach((ignored, claim) -> {
            if (claim.isExpired(now)) {
                claims.remove(ignored, claim);
            }
        });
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

    // The ephemeral port makes this unique per connection and unchanged across the phase switch
    private static String connectionKey(PlayerConnection connection) {
        return String.valueOf(connection.getAddress());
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
