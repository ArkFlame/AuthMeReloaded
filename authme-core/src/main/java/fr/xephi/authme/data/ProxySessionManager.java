package fr.xephi.authme.data;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import fr.xephi.authme.initialization.HasCleanup;

import javax.inject.Inject;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class ProxySessionManager implements HasCleanup {

    static final long SESSION_EXPIRY_SECONDS = 15;
    /** Proxy login requests are transient; the bound prevents a flood from growing without limit. */
    static final int MAX_ACTIVE_SESSIONS = 1024;

    private final Cache<String, ProxyLoginRequest> activeProxySessions;

    @Inject
    public ProxySessionManager() {
        this(CacheBuilder.newBuilder()
            .expireAfterWrite(SESSION_EXPIRY_SECONDS, TimeUnit.SECONDS)
            .maximumSize(MAX_ACTIVE_SESSIONS)
            .build());
    }

    /** Package-private so tests can supply a bounded cache with a controllable ticker. */
    ProxySessionManager(Cache<String, ProxyLoginRequest> activeProxySessions) {
        this.activeProxySessions = activeProxySessions;
    }

    /**
     * Stores an auto-login request coming from the proxy.
     *
     * @param name the player's name
     * @param verifiedPremiumUuid the Mojang UUID cryptographically verified by the proxy, or null
     */
    public void processProxySessionMessage(String name, UUID verifiedPremiumUuid) {
        String normalizedName = name.toLowerCase(Locale.ROOT);
        activeProxySessions.put(normalizedName, new ProxyLoginRequest(normalizedName, verifiedPremiumUuid));
    }

    /**
     * Process a proxy session message from AuthMeBungee
     *
     * @param name the player to process
     */
    public void processProxySessionMessage(String name) { processProxySessionMessage(name, null); }

    /**
     * Returns if the player should be logged in or not
     *
     * @param name the name of the player to check
     * @return true if player has to be logged in, false otherwise
     */
    public boolean shouldResumeSession(String name) {
        return getLoginRequest(name) != null;
    }

    /**
     * Returns the current auto-login request for the player, or null if none is queued.
     *
     * @param name the player name
     * @return the queued proxy login request, or null
     */
    public ProxyLoginRequest getLoginRequest(String name) {
        return activeProxySessions.getIfPresent(name.toLowerCase(Locale.ROOT));
    }

    /**
     * Removes and returns the current auto-login request for the player.
     *
     * @param name the player name
     * @return the queued proxy login request, or null
     */
    public ProxyLoginRequest consumeLoginRequest(String name) {
        return activeProxySessions.asMap().remove(name.toLowerCase(Locale.ROOT));
    }

    /**
     * Removes the queued auto-login request for the given player.
     *
     * @param name the player name
     */
    public void removeLoginRequest(String name) { consumeLoginRequest(name); }

    @Override
    public void performCleanup() { activeProxySessions.cleanUp(); }

    /** Package-private so tests can verify that cleanup actually drops expired entries. */
    int activeSessionCount() { return (int) activeProxySessions.size(); }

    public static final class ProxyLoginRequest {
        private final String playerName;
        private final UUID verifiedPremiumUuid;

        public ProxyLoginRequest(String playerName, UUID verifiedPremiumUuid) {
            this.playerName = Objects.requireNonNull(playerName, "playerName");
            this.verifiedPremiumUuid = verifiedPremiumUuid;
        }

        public String playerName() { return playerName; }
        public UUID verifiedPremiumUuid() { return verifiedPremiumUuid; }
    }
}
