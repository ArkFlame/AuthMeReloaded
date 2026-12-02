package fr.xephi.authme.service;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.events.RestoreSessionEvent;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.permission.PlayerStatePermission;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.util.PlayerUtils;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static fr.xephi.authme.util.Utils.MILLIS_PER_MINUTE;

/**
 * Handles the user sessions.
 */
public class SessionService implements Reloadable {

    /** Upper bound on concurrent resume checks so a name flood cannot grow the in-flight set. */
    private static final int MAX_IN_FLIGHT_CHECKS = 1024;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(SessionService.class);
    private final CommonService service;
    private final BukkitService bukkitService;
    private final DataSource database;
    private final PermissionsManager permissionsManager;

    private final PendingPremiumCache pendingPremiumCache;
    private final Set<String> inFlightChecks = ConcurrentHashMap.newKeySet();

    private volatile boolean isEnabled;
    private volatile int sessionsTimeout;

    @Inject
    SessionService(CommonService service, BukkitService bukkitService, DataSource database,
                   PermissionsManager permissionsManager, PendingPremiumCache pendingPremiumCache) {
        this.pendingPremiumCache = pendingPremiumCache;
        this.service = service;
        this.bukkitService = bukkitService;
        this.database = database;
        this.permissionsManager = permissionsManager;
        reload();
    }

    /**
     * Returns whether the player has a session he can resume.
     *
     * @param player the player to check
     * @return true if there is a current session, false otherwise
     */
    // Only the claim (has-session -> revoke) needs mutual exclusion: two concurrent joins must not
    // both resume the same stored session. The claim is a bounded in-flight name set so the blocking
    // data source calls run outside any global monitor.
    public boolean canResumeSession(Player player) {
        final String name = player.getName();
        if (!isEnabled) {
            return false;
        }
        if (pendingPremiumCache != null && pendingPremiumCache.isPending(name)) {
            return false;
        }
        // Evaluate resumption blockers before touching the stored session: a session that cannot be
        // resumed must not be revoked.
        if (permissionsManager.hasPermission(player, PlayerStatePermission.DISABLE_SESSION)) {
            return false;
        }
        final String claimKey = name.toLowerCase(Locale.ROOT);
        if (!claimSession(claimKey)) {
            return false;
        }
        try {
            return tryResumeSession(player, name);
        } finally {
            inFlightChecks.remove(claimKey);
        }
    }

    private boolean claimSession(String claimKey) {
        return inFlightChecks.size() < MAX_IN_FLIGHT_CHECKS && inFlightChecks.add(claimKey);
    }

    private boolean tryResumeSession(Player player, String name) {
        if (!database.hasSession(name)) {
            return false;
        }
        SessionState state = fetchSessionStatus(name, database.getAuth(name), PlayerUtils.getPlayerIp(player));
        if (state != SessionState.VALID) {
            if (state == SessionState.IP_CHANGED) {
                service.send(player, MessageKey.SESSION_EXPIRED);
            }
            return false;
        }
        // The event runs while this name holds the in-flight claim, so a concurrent restore is rejected
        // until the outcome is known. The stored session is consumed only when no listener cancelled it;
        // a cancelled restore leaves the session in place for a later join.
        RestoreSessionEvent event = bukkitService.createAndCallEvent(
            isAsync -> new RestoreSessionEvent(player, isAsync));
        if (event.isCancelled()) {
            return false;
        }
        database.setUnlogged(name);
        database.revokeSession(name);
        return true;
    }

    /**
     * Returns whether the given player name has a valid resumable session for the supplied IP address.
     * This check is side-effect free and can be used before a Bukkit {@link Player} instance exists.
     * The permission is checked again against the player in {@link #canResumeSession(Player)} before login.
     *
     * @param playerName the player name
     * @param ipAddress the player's IP address
     * @return true if the player's session is currently valid, false otherwise
     */
    public boolean hasValidSession(String playerName, String ipAddress) {
        if (!isEnabled || ipAddress == null || !database.hasSession(playerName)
            || permissionsManager.hasPermissionOffline(playerName, PlayerStatePermission.DISABLE_SESSION)) {
            return false;
        }

        return fetchSessionStatus(playerName, database.getAuth(playerName), ipAddress) == SessionState.VALID;
    }

    /**
     * Checks if the given Player has a current session by comparing its properties
     * with the given PlayerAuth's.
     *
     * @param playerName the player name associated with the session check
     * @param auth the player auth
     * @param ipAddress the player's IP address
     * @return SessionState based on the state of the session (VALID, NOT_VALID, OUTDATED, IP_CHANGED)
     */
    private SessionState fetchSessionStatus(String playerName, PlayerAuth auth, String ipAddress) {
        if (auth == null) {
            logger.warning("No PlayerAuth in database for '" + playerName + "' during session check");
            return SessionState.NOT_VALID;
        } else if (auth.getLastLogin() == null) {
            return SessionState.NOT_VALID;
        }
        long now = System.currentTimeMillis();
        long lastLogin = auth.getLastLogin();

        // Reject future or invalid (negative) timestamps before subtracting so the elapsed time
        // cannot overflow, and treat a session created at the current instant as still valid.
        if (lastLogin >= 0 && lastLogin <= now
            && now - lastLogin < sessionsTimeout * MILLIS_PER_MINUTE) {
            return ipAddress.equals(auth.getLastIp()) ? SessionState.VALID : SessionState.IP_CHANGED;
        }
        return SessionState.OUTDATED;
    }

    public void grantSession(Player player) {
        if (isEnabled && !permissionsManager.hasPermission(player, PlayerStatePermission.DISABLE_SESSION)) {
            database.grantSession(player.getName());
        }
    }

    public void revokeSession(String name) {
        database.revokeSession(name);
    }

    @Override
    public void reload() {
        Boolean enabled = service.getProperty(PluginSettings.SESSIONS_ENABLED);
        Integer timeout = service.getProperty(PluginSettings.SESSIONS_TIMEOUT);
        this.isEnabled = enabled != null && enabled;
        this.sessionsTimeout = timeout != null ? timeout : 0;
    }

    /** Possible outcomes of checking a player's stored session against their current login. */
    private enum SessionState {
        VALID,
        NOT_VALID,
        OUTDATED,
        IP_CHANGED
    }
}
