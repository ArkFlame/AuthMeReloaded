package fr.xephi.authme.process.login;

import com.google.common.annotations.VisibleForTesting;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.TempbanManager;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.captcha.LoginCaptchaManager;
import fr.xephi.authme.data.limbo.LimboMessageType;
import fr.xephi.authme.data.limbo.LimboPlayer;
import fr.xephi.authme.data.limbo.LimboPlayerState;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.events.AuthMeAsyncPreLoginEvent;
import fr.xephi.authme.events.FailedLoginEvent;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.mail.EmailService;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.permission.AdminPermission;
import fr.xephi.authme.permission.PlayerPermission;
import fr.xephi.authme.platform.DialogAdapter;
import fr.xephi.authme.process.AsynchronousProcess;
import fr.xephi.authme.process.ProcessSharedActions;
import fr.xephi.authme.process.SyncProcessManager;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogStateService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.SessionService;
import fr.xephi.authme.service.bungeecord.BungeeSender;
import fr.xephi.authme.settings.commandconfig.CommandManager;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import fr.xephi.authme.settings.properties.EmailSettings;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import fr.xephi.authme.util.PlayerUtils;
import fr.xephi.authme.util.Utils;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Asynchronous task for a player login. */
public class AsynchronousLogin implements AsynchronousProcess {

    private final ConsoleLogger logger;

    /** Lowercase names of players whose login is currently being processed, to ignore duplicate requests. */
    private final Set<String> loginsInProgress = Collections.newSetFromMap(new ConcurrentHashMap<>());

    @Inject
    private DataSource dataSource;

    @Inject
    private CommonService service;

    @Inject
    private PlayerCache playerCache;

    @Inject
    private SyncProcessManager syncProcessManager;

    @Inject
    private BukkitService bukkitService;

    @Inject
    private PasswordSecurity passwordSecurity;

    @Inject
    private LoginCaptchaManager loginCaptchaManager;

    @Inject
    private TempbanManager tempbanManager;

    @Inject
    private LimboService limboService;

    @Inject
    private EmailService emailService;

    @Inject
    private SessionService sessionService;

    @Inject
    private BungeeSender bungeeSender;

    @Inject
    private DialogAdapter dialogAdapter;

    @Inject
    private DialogWindowService dialogWindowService;

    @Inject
    private DialogStateService dialogStateService;

    @Inject
    private CommandManager commandManager;

    AsynchronousLogin() {
        logger = ConsoleLoggerFactory.get(AsynchronousLogin.class);
    }

    /** Processes a player's login request. */
    public void login(Player player, String password) {
        login(player, password, false, false);
    }

    /** Logs a player in without requiring a password. */
    public void forceLogin(Player player) {
        login(player, null, false, false, null);
    }

    /**
     * Logs a player in without a password, reusing the account the caller already fetched in the same
     * flow instead of reading it again. The caller guarantees the auth belongs to this player.
     */
    public void forceLogin(Player player, PlayerAuth knownAuth) {
        login(player, null, false, false, knownAuth);
    }

    /** Logs a player in without a password, initiated by the proxy: quiet and no BungeeCord redirect. */
    public void forceLoginFromProxy(Player player) {
        login(player, null, true, true, null);
    }

    /** Proxy-initiated passwordless login that reuses an account already fetched by the caller. */
    public void forceLoginFromProxy(Player player, PlayerAuth knownAuth) {
        login(player, null, true, true, knownAuth);
    }

    void login(Player player, String password, boolean quiet, boolean proxyInitiated) {
        login(player, password, quiet, proxyInitiated, null);
    }

    /**
     * Shared login implementation; a null password forces the login without password or TOTP checks.
     *
     * @param quiet suppresses player messages
     * @param proxyInitiated the login came from the proxy, so no BungeeCord redirect is sent;
     *                       deliberately separate from {@code quiet} so a future quiet non-proxy
     *                       path still redirects the player back to the correct backend
     * @param knownAuth the account already fetched for this player in the current flow, or null to
     *                  read it from the data source
     */
    private void login(Player player, String password, boolean quiet, boolean proxyInitiated,
                       PlayerAuth knownAuth) {
        String name = player.getName();
        String lowerCaseName = name.toLowerCase(Locale.ROOT);
        // A quit already in progress owns the auth state; do not log a departing player back in.
        if (ProcessSharedActions.isQuittingNormalized(lowerCaseName)) {
            return;
        }
        // Ignore a duplicate request while the same player's login is still being processed
        if (!loginsInProgress.add(lowerCaseName)) {
            return;
        }
        try {
            PlayerAuth auth = getPlayerAuth(player, lowerCaseName, quiet, knownAuth);
            if (auth == null) {
                return;
            }
            // Resolve the IP once for the whole login call and pass it to every check that needs it
            String ip = PlayerUtils.getPlayerIp(player);
            // The per-IP limit is checked last so it cannot be probed without knowing the password
            if (!firePreLoginEvent(player)
                || (password != null && !checkPlayerInfo(player, name, lowerCaseName, ip, auth, password))
                || isOverIpLimit(player, ip, quiet)) {
                return;
            }
            if (password != null && auth.getTotpKey() != null) {
                LimboPlayer limbo = limboService.getLimboPlayer(player);
                if (limbo == null) {
                    service.send(player, MessageKey.LOGIN_MESSAGE);
                    return;
                }
                limboService.resetMessageTask(player, LimboMessageType.TOTP_CODE);
                limbo.setState(LimboPlayerState.TOTP_REQUIRED);
                showTotpDialogIfEnabled(player, lowerCaseName);
            } else {
                doPerformLogin(player, name, lowerCaseName, ip, auth, proxyInitiated);
            }
        } finally {
            loginsInProgress.remove(lowerCaseName);
        }
    }

    /**
     * Returns the player's auth object, or null if the player does not exist or may not log in.
     * A non-null {@code knownAuth} replaces the data source lookup; the remaining checks still apply.
     */
    private PlayerAuth getPlayerAuth(Player player, String lowerCaseName, boolean quiet, PlayerAuth knownAuth) {
        if (playerCache.isAuthenticated(lowerCaseName)) {
            sendUnlessQuiet(player, MessageKey.ALREADY_LOGGED_IN_ERROR, quiet);
            return null;
        }

        PlayerAuth auth = knownAuth != null ? knownAuth : dataSource.getAuth(lowerCaseName);
        if (auth == null) {
            sendUnlessQuiet(player, MessageKey.UNKNOWN_USER, quiet);
            // Recreate the message task to immediately send the message again as response
            limboService.resetMessageTask(player, LimboMessageType.REGISTER);
            return null;
        }

        if (!service.getProperty(DatabaseSettings.MYSQL_COL_GROUP).isEmpty()
            && auth.getGroupId() == service.getProperty(HooksSettings.NON_ACTIVATED_USERS_GROUP)) {
            sendUnlessQuiet(player, MessageKey.ACCOUNT_NOT_ACTIVATED, quiet);
            return null;
        }
        return auth;
    }

    private void sendUnlessQuiet(Player player, MessageKey key, boolean quiet) {
        if (!quiet) {
            service.send(player, key);
        }
    }

    /** Sends the already-logged-in message and returns true if the per-IP login limit is reached. */
    private boolean isOverIpLimit(Player player, String ip, boolean quiet) {
        if (hasReachedMaxLoggedInPlayersForIp(player, ip)) {
            sendUnlessQuiet(player, MessageKey.ALREADY_LOGGED_IN_ERROR, quiet);
            return true;
        }
        return false;
    }

    /** Fires the pre-login event; true if no listener cancelled the login. */
    private boolean firePreLoginEvent(Player player) {
        AuthMeAsyncPreLoginEvent event = new AuthMeAsyncPreLoginEvent(player,
            service.getProperty(PluginSettings.USE_ASYNC_TASKS));
        bukkitService.callEvent(event);
        return event.canLogin();
    }

    /** Checks captcha and password for a regular login; true if the password matches. */
    private boolean checkPlayerInfo(Player player, String name, String lowerCaseName, String ip, PlayerAuth auth,
                                    String password) {
        // If captcha is required send a message to the player and deny to log in
        if (loginCaptchaManager.isCaptchaRequired(lowerCaseName)) {
            service.send(player, MessageKey.USAGE_CAPTCHA, loginCaptchaManager.getCaptchaCodeOrGenerateNew(lowerCaseName));
            return false;
        }

        // Increase the counts here before knowing the result of the login.
        loginCaptchaManager.increaseLoginFailureCount(lowerCaseName);
        tempbanManager.increaseCount(ip, lowerCaseName);

        if (!passwordSecurity.comparePassword(password, auth.getPassword(), name)) {
            handleWrongPassword(player, name, lowerCaseName, auth, ip);
            return false;
        }
        return true;
    }

    /** Handles a login with wrong password. */
    private void handleWrongPassword(Player player, String name, String lowerCaseName, PlayerAuth auth, String ip) {
        logger.fine(name + " used the wrong password");

        bukkitService.createAndCallEvent(isAsync -> new FailedLoginEvent(player, isAsync));
        if (tempbanManager.shouldTempban(ip)) {
            tempbanManager.tempbanPlayer(player);
        } else if (service.getProperty(RestrictionSettings.KICK_ON_WRONG_PASSWORD)) {
            // Resolve the localized message on the player's thread; only the kick itself used to be scheduled.
            bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () ->
                ProcessSharedActions.kickPlayer(bukkitService, player,
                    service.retrieveSingleMessage(player, MessageKey.WRONG_PASSWORD)));
        } else {
            service.send(player, MessageKey.WRONG_PASSWORD);

            // If the authentication fails check if Captcha is required and send a message to the player
            if (loginCaptchaManager.isCaptchaRequired(lowerCaseName)) {
                limboService.muteMessageTask(player);
                service.send(player, MessageKey.USAGE_CAPTCHA,
                    loginCaptchaManager.getCaptchaCodeOrGenerateNew(lowerCaseName));
            } else if (emailService.hasAllInformation() && !Utils.isEmailEmpty(auth.getEmail())) {
                service.send(player, MessageKey.FORGOT_PASSWORD_MESSAGE);
            }
        }
    }

    private void showTotpDialogIfEnabled(Player player, String lowerCaseName) {
        boolean dialogEnabled = service.getProperty(RegistrationSettings.USE_DIALOG_UI)
            || service.getProperty(RegistrationSettings.USE_PREJOIN_DIALOG_UI);
        if (dialogEnabled && dialogAdapter.isDialogSupported()) {
            bukkitService.runTaskLater(player, () -> {
                if (!player.isOnline() || playerCache.isAuthenticated(lowerCaseName)) {
                    return;
                }
                dialogAdapter.showTotpDialog(player, dialogWindowService.createTotpDialog(player));
                dialogStateService.markDialogOpen(player);
            }, 1L);
        }
    }

    /** Sets the player to the logged in state. */
    public void performLogin(Player player, PlayerAuth auth) {
        // Callers outside the login flow have no IP resolved yet; doPerformLogin resolves it lazily
        String name = player.getName();
        doPerformLogin(player, name, name.toLowerCase(Locale.ROOT), null, auth, false);
    }

    private void doPerformLogin(Player player, String name, String lowerCaseName, String ip, PlayerAuth auth,
                                boolean proxyInitiated) {
        if (ProcessSharedActions.isQuittingNormalized(lowerCaseName)) {
            return;
        }
        // A concurrent login attempt may have authenticated the player already; never log in twice
        if (playerCache.isAuthenticated(lowerCaseName)) {
            logger.fine("Player '" + name + "' is already authenticated, aborted duplicate login");
            return;
        }
        if (!player.isOnline()) {
            logger.warning("Player '" + name + "' wasn't online during login process, aborted...");
            return;
        }
        // Work on a detached copy: the argument may be the instance shared with the cache, which
        // must never be mutated in place off its owner.
        auth = auth.copy();
        boolean isFirstLogin = auth.getLastLogin() == null;
        // Update auth to reflect this new login
        if (ip == null) {
            ip = PlayerUtils.getPlayerIp(player);
        }
        auth.setRealName(name);
        auth.setLastLogin(System.currentTimeMillis());
        auth.setLastIp(ip);
        // DataSource only exposes updateSession (IP, last login, real name) and a separate setLogged;
        // there is no combined login write to fold them into (only updateOnQuit batches). Adding one
        // would change the public DataSource contract, so the two round trips stay.
        dataSource.updateSession(auth);

        // Successful login, so reset the captcha & temp ban count
        loginCaptchaManager.resetLoginFailureCount(lowerCaseName);
        tempbanManager.resetCount(ip, lowerCaseName);

        // makes player loggedin
        playerCache.updatePlayer(auth);
        dataSource.setLogged(lowerCaseName);
        sessionService.grantSession(player);

        // Recheck after committing the auth: a quit may have started while the database was busy.
        if (!player.isOnline() || ProcessSharedActions.isQuittingNormalized(lowerCaseName)) {
            // Undo only the state this login wrote. If a newer connection now owns the cache entry, it also
            // owns the logged flag and the session, so they are left alone.
            if (playerCache.removePlayerIfNotReplaced(lowerCaseName, auth)) {
                dataSource.setUnlogged(lowerCaseName);
                sessionService.revokeSession(lowerCaseName);
            }
            logger.warning("Player '" + name + "' quit during the login process, login reverted");
            return;
        }

        // Other accounts are read only when something consumes them: the display or the login commands.
        // Read after the quit recheck so a reverted login does not query them at all.
        List<String> auths = needsOtherAccounts()
            ? dataSource.getAllAuthsByIp(ip)
            : Collections.<String>emptyList();

        // Announce only a login that survived the quit recheck; a reverted login must not report success.
        service.send(player, MessageKey.LOGIN_SUCCESS);
        displayOtherAccounts(auths, name);
        if (service.getProperty(EmailSettings.RECALL_PLAYERS) && Utils.isEmailEmpty(auth.getEmail())) {
            service.send(player, MessageKey.ADD_EMAIL_MESSAGE);
        }
        logger.fine(name + " logged in " + ip);

        ProcessSharedActions.sendLoginMessageToProxy(bukkitService, bungeeSender, player);
        // Schedule the sync login task last so it runs after the current task
        if (proxyInitiated) {
            syncProcessManager.processSyncPlayerLoginFromProxy(player, isFirstLogin, auths);
        } else {
            syncProcessManager.processSyncPlayerLogin(player, isFirstLogin, auths);
        }
    }

    private boolean needsOtherAccounts() {
        return service.getProperty(RestrictionSettings.DISPLAY_OTHER_ACCOUNTS)
            || commandManager.hasLoginOrFirstLoginCommands();
    }

    /** Sends info about the other accounts owned by the given player to the configured users. */
    void displayOtherAccounts(List<String> auths, String playerName) {
        int accountCount = auths.size();
        if (!service.getProperty(RestrictionSettings.DISPLAY_OTHER_ACCOUNTS) || accountCount <= 1) {
            return;
        }

        logger.fine("The user " + playerName + " has " + accountCount + " accounts:");
        String countArg = Integer.toString(accountCount);
        // Resolve the recipients once, then send everything in a single global-region task instead of
        // scheduling one task per recipient (a restart with many players otherwise queues O(n^2) tasks).
        // Recipients are resolved before the account names are looked up: with nobody allowed to see the
        // list, the per-account lookups and the message are never built.
        List<Player> recipients = new ArrayList<>();
        List<String> headers = new ArrayList<>();
        for (Player onlinePlayer : bukkitService.getOnlinePlayers()) {
            String header;
            if (onlinePlayer.getName().equalsIgnoreCase(playerName)
                && service.hasPermission(onlinePlayer, PlayerPermission.SEE_OWN_ACCOUNTS)) {
                header = service.retrieveSingleMessage(onlinePlayer, MessageKey.ACCOUNTS_OWNED_SELF, countArg);
            } else if (service.hasPermission(onlinePlayer, AdminPermission.SEE_OTHER_ACCOUNTS)) {
                header = service.retrieveSingleMessage(onlinePlayer, MessageKey.ACCOUNTS_OWNED_OTHER,
                    playerName, countArg);
            } else {
                continue;
            }
            recipients.add(onlinePlayer);
            headers.add(header);
        }
        if (recipients.isEmpty()) {
            return;
        }

        String message = buildOtherAccountsMessage(auths, accountCount);
        logger.fine(message);
        bukkitService.runOnGlobalRegion(() -> {
            for (int i = 0; i < recipients.size(); i++) {
                Player recipient = recipients.get(i);
                recipient.sendMessage(headers.get(i));
                recipient.sendMessage(message);
            }
        });
    }

    /** Builds the one-line account list; online accounts are highlighted in green. */
    private String buildOtherAccountsMessage(List<String> auths, int accountCount) {
        StringBuilder builder = new StringBuilder(16 + accountCount * 24).append(ChatColor.GRAY);
        boolean first = true;
        for (String currentName : auths) {
            if (!first) {
                builder.append(", ");
            }
            first = false;
            Player currentPlayer = bukkitService.getPlayerExact(currentName);
            if (currentPlayer != null && currentPlayer.isOnline()) {
                builder.append(ChatColor.GREEN).append(currentPlayer.getName()).append(ChatColor.GRAY);
            } else {
                builder.append(currentName);
            }
        }
        return builder.append('.').toString();
    }

    /** True when the maximum number of logged in players per IP address has been reached. */
    @VisibleForTesting
    boolean hasReachedMaxLoggedInPlayersForIp(Player player, String ip) {
        int maxLoggedInPerIp = service.getProperty(RestrictionSettings.MAX_LOGIN_PER_IP);
        // Do not perform the check if player has multiple accounts permission or if IP is localhost
        if (maxLoggedInPerIp <= 0 || ProcessSharedActions.isExemptFromIpLimit(service, player, ip)) {
            return false;
        }

        // Count logged in players with same IP address. The logged flag lives in the (possibly shared)
        // database, so the local player cache is not authoritative for it; stop querying as soon as
        // the limit is reached instead of checking every remaining online player.
        String name = player.getName();
        int count = 0;
        for (Player onlinePlayer : bukkitService.getOnlinePlayers()) {
            String onlineName = onlinePlayer.getName();
            // The caller's IP was already resolved; do not look its socket address up a second time
            if ((onlinePlayer == player || PlayerUtils.hasIp(onlinePlayer, ip))
                && !onlineName.equals(name)
                && dataSource.isLogged(onlineName)) {
                if (++count >= maxLoggedInPerIp) {
                    return true;
                }
            }
        }
        return false;
    }
}
