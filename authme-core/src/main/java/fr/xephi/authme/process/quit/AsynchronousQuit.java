package fr.xephi.authme.process.quit;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.data.VerificationCodeManager;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.limbo.LimboPlayer;
import fr.xephi.authme.data.limbo.LimboPlayerState;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.process.AsynchronousProcess;
import fr.xephi.authme.process.ProcessSharedActions;
import fr.xephi.authme.process.SyncProcessManager;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogStateService;
import fr.xephi.authme.service.PasswordRecoveryService;
import fr.xephi.authme.service.PremiumLoginVerifier;
import fr.xephi.authme.service.TeleportationService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.SpawnLoader;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import fr.xephi.authme.util.PlayerUtils;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.Locale;

/**
 * Async process called when a player quits the server.
 */
public class AsynchronousQuit implements AsynchronousProcess {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(AsynchronousQuit.class);

    @Inject
    private AuthMe plugin;

    @Inject
    private DataSource database;

    @Inject
    private CommonService service;

    @Inject
    private PlayerCache playerCache;

    @Inject
    private SyncProcessManager syncProcessManager;

    @Inject
    private SpawnLoader spawnLoader;

    @Inject
    private ValidationService validationService;

    @Inject
    private VerificationCodeManager codeManager;

    @Inject
    private TeleportationService teleportationService;

    @Inject
    private DialogStateService dialogStateService;

    @Inject
    private ProxySessionManager proxySessionManager;

    @Inject
    private PremiumLoginVerifier premiumLoginVerifier;

    @Inject
    private PasswordRecoveryService passwordRecoveryService;

    @Inject
    private LimboService limboService;

    AsynchronousQuit() {
    }

    /**
     * Processes that the given player has quit the server.
     *
     * @param player the player who left
     */
    public void processQuit(Player player) {
        if (player == null) {
            return;
        }
        String realName = player.getName();
        if (validationService.isUnrestricted(realName)) {
            return;
        }
        String name = realName.toLowerCase(Locale.ROOT);
        // Mark before touching the cache or the database: an in-flight login must see that this
        // player is quitting and must not re-authenticate it after the cleanup below.
        if (!ProcessSharedActions.beginQuitNormalized(name)) {
            return;
        }
        boolean cacheCleared = false;
        try {
            teleportationService.clearOriginalJoinLocation(name);
            dialogStateService.clearDialogOpen(player);
            passwordRecoveryService.removeFromSuccessfulRecovery(player);
            proxySessionManager.removeLoginRequest(name);
            premiumLoginVerifier.removeVerified(name);
            // A pending password or 2FA state belongs to this connection only. On Folia the sync quit that
            // normally discards the limbo never runs, so reset it: the next connection must authenticate again.
            LimboPlayer limbo = limboService.getLimboPlayer(player);
            if (limbo != null) {
                limbo.setState(LimboPlayerState.PASSWORD_REQUIRED);
            }
            // One lookup supplies both the logged-in flag and the address fallback.
            PlayerAuth cachedAuth = playerCache.getAuth(name);
            boolean wasLoggedIn = cachedAuth != null;

            boolean sessionsEnabled = wasLoggedIn
                && Boolean.TRUE.equals(service.getProperty(PluginSettings.SESSIONS_ENABLED));
            try {
                if (wasLoggedIn) {
                    // One snapshot supplies every column of the quit write.
                    PlayerAuth auth = PlayerAuth.builder().name(name).realName(realName)
                        .lastIp(quitIp(player, cachedAuth)).lastLogin(System.currentTimeMillis()).build();
                    // The builder defaults the world to "world"; a null world marks that no
                    // quit location was resolved, so the batch must leave those columns alone.
                    auth.setWorld(null);
                    if (Boolean.TRUE.equals(service.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION))) {
                        try {
                            auth.setQuitLocation(spawnLoader.getPlayerLocationOrSpawn(player));
                            if (sessionsEnabled) {
                                database.updateQuitLoc(auth);
                            }
                        } catch (RuntimeException e) {
                            logger.warning("Could not save the quit location of '" + name + "': " + e.getMessage());
                        }
                    }
                    if (sessionsEnabled) {
                        // A session may be resumed on the next join, so it must not be revoked here.
                        database.updateSession(auth);
                    } else {
                        // One statement for ip, session columns, location and both flags.
                        database.updateOnQuit(auth);
                    }
                }
            } finally {
                //always unauthenticate the player - use session only for auto logins on the same ip
                playerCache.removePlayer(name);
                cacheCleared = true;
                codeManager.unverify(name);

                try {
                    // The batched write already cleared the logged-in flag when sessions are disabled.
                    if (wasLoggedIn && sessionsEnabled) {
                        database.setUnlogged(name);
                    }
                } finally {
                    try {
                        if (plugin.isEnabled()) {
                            syncProcessManager.processSyncPlayerQuit(player, wasLoggedIn);
                        }
                    } finally {
                        // An unauthenticated quit touches no datasource state, so there is nothing to drop.
                        if (wasLoggedIn) {
                            database.invalidateCache(name);
                        }
                    }
                }
            }
        } finally {
            // Fail closed: whichever step threw before the datasource cleanup, the name must not stay authenticated.
            if (!cacheCleared) {
                playerCache.removePlayer(name);
            }
            ProcessSharedActions.endQuitNormalized(name);
        }
    }

    /** The address can already be gone at quit time: keep the IP the player logged in with instead of failing. */
    private static String quitIp(Player player, PlayerAuth cachedAuth) {
        if (player.getAddress() != null && player.getAddress().getAddress() != null) {
            return PlayerUtils.getPlayerIp(player);
        }
        return cachedAuth == null ? null : cachedAuth.getLastIp();
    }

}
