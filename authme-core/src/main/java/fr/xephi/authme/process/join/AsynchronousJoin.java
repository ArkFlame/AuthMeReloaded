package fr.xephi.authme.process.join;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.events.PlayerPreAuthEvent;
import fr.xephi.authme.events.ProtectInventoryEvent;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.output.LogLevel;
import fr.xephi.authme.permission.PlayerStatePermission;
import fr.xephi.authme.platform.DialogAdapter;
import fr.xephi.authme.process.AsynchronousProcess;
import fr.xephi.authme.process.ProcessSharedActions;
import fr.xephi.authme.process.login.AsynchronousLogin;
import fr.xephi.authme.process.register.RegisterSecondaryArgument;
import fr.xephi.authme.process.register.RegistrationType;
import fr.xephi.authme.process.register.AsyncRegister;
import fr.xephi.authme.process.register.executors.ApiPasswordRegisterParams;
import fr.xephi.authme.process.register.executors.EmailRegisterParams;
import fr.xephi.authme.process.register.executors.PasswordRegisterParams;
import fr.xephi.authme.process.register.executors.RegistrationMethod;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogStateService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.FloodgateService;
import fr.xephi.authme.service.PendingPremiumCache;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.PremiumLoginVerifier;
import fr.xephi.authme.service.PremiumService;
import fr.xephi.authme.service.PluginHookService;
import fr.xephi.authme.service.ProxyLoginRequestValidator;
import fr.xephi.authme.service.SessionService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.service.bungeecord.BungeeSender;
import fr.xephi.authme.settings.WelcomeMessageConfiguration;
import fr.xephi.authme.mail.EmailService;
import fr.xephi.authme.service.PasswordRecoveryService;
import fr.xephi.authme.service.RecoveryCodeService;
import fr.xephi.authme.settings.commandconfig.CommandManager;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.PremiumSettings;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.PlayerUtils;
import fr.xephi.authme.util.RandomStringUtils;
import fr.xephi.authme.util.Utils;
import org.bukkit.GameMode;
import org.bukkit.Server;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.net.InetSocketAddress;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import static fr.xephi.authme.service.BukkitService.TICKS_PER_SECOND;
import static fr.xephi.authme.settings.properties.RestrictionSettings.PROTECT_INVENTORY_BEFORE_LOGIN;

/**
 * Asynchronous process for when a player joins.
 */
public class AsynchronousJoin implements AsynchronousProcess {

    /** Upper bound for waiting on {@link PlayerPreAuthEvent} listeners before continuing the regular join. */
    private long preAuthEventTimeoutMillis = 10_000L;

    /** Ticks between join retries while the previous session's quit is still being processed. */
    private static final long QUIT_RETRY_DELAY_TICKS = 5L;

    /** Maximum number of retries before a stuck quit marker is treated as a failed join. */
    private static final int MAX_QUIT_RETRIES = 5;

    /** Lowercase names whose join is in progress; a second JOIN event for the same player is ignored. */
    private final Set<String> joining = ConcurrentHashMap.newKeySet();

    /** Pending quit-retry tasks by lowercase name, so a disable can cancel them and release the claim. */
    private final Map<String, CancellableTask> pendingRetries = new ConcurrentHashMap<>();

    /** Overrides the pre-auth event wait bound (for tests). */
    void setPreAuthEventTimeoutMillis(long millis) {
        this.preAuthEventTimeoutMillis = millis;
    }

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(AsynchronousJoin.class);

    @Inject
    private Server server;

    @Inject
    private DataSource database;

    @Inject
    private CommonService service;

    @Inject
    private LimboService limboService;

    @Inject
    private PluginHookService pluginHookService;

    @Inject
    private BukkitService bukkitService;

    @Inject
    private AsynchronousLogin asynchronousLogin;

    @Inject
    private AsyncRegister asyncRegister;

    @Inject
    private CommandManager commandManager;

    @Inject
    private ValidationService validationService;

    @Inject
    private WelcomeMessageConfiguration welcomeMessageConfiguration;

    @Inject
    private SessionService sessionService;

    @Inject
    private PlayerCache playerCache;

    @Inject
    private BungeeSender bungeeSender;

    @Inject
    private ProxySessionManager proxySessionManager;

    @Inject
    private DialogAdapter dialogAdapter;

    @Inject
    private DialogWindowService dialogWindowService;

    @Inject
    private DialogStateService dialogStateService;

    @Inject
    private PreJoinDialogService preJoinDialogService;

    @Inject
    private PremiumLoginVerifier premiumLoginVerifier;

    @Inject
    private PendingPremiumCache pendingPremiumCache;

    @Inject
    private PremiumService premiumService;

    @Inject
    private FloodgateService floodgateService;

    @Inject
    private ProxyLoginRequestValidator proxyLoginRequestValidator;

    @Inject
    private EmailService emailService;

    @Inject
    private PasswordRecoveryService passwordRecoveryService;

    @Inject
    private RecoveryCodeService recoveryCodeService;

    AsynchronousJoin() {
    }

    /** Logs a FINE message, building it only when FINE logging is enabled. */
    private void fine(Supplier<String> message) {
        if (logger.getLogLevel().includes(LogLevel.FINE)) {
            logger.fine(message.get());
        }
    }

    /**
     * Processes the given player that has just joined.
     *
     * @param player the player to process
     */
    public void processJoin(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        String name = player.getName().toLowerCase(Locale.ROOT);
        // A duplicate JOIN event must not create a second limbo player or run conflicting tasks.
        if (!joining.add(name)) {
            fine(() -> "Ignoring duplicate join event for " + player.getName());
            return;
        }
        runJoinAttempt(player, name, 0);
    }

    /**
     * Runs a join attempt, retrying briefly while the previous session's quit still owns the player.
     * The duplicate-join guard stays claimed across retries and is released on every terminal path.
     */
    private void runJoinAttempt(Player player, String name, int retries) {
        // This attempt's task (if any) is running now; it no longer needs cancelling.
        pendingRetries.remove(name);
        // processJoin() already checked online for the first attempt; only retries need a fresh check.
        if (retries > 0 && !player.isOnline()) {
            joining.remove(name);
            return;
        }
        if (!ProcessSharedActions.isQuittingNormalized(name)) {
            try {
                processJoinInternal(player, name);
            } finally {
                joining.remove(name);
            }
            return;
        }
        if (retries < MAX_QUIT_RETRIES) {
            try {
                CancellableTask retry = bukkitService.runTaskLater(player,
                    () -> runJoinAttempt(player, name, retries + 1), QUIT_RETRY_DELAY_TICKS);
                pendingRetries.put(name, retry);
                return; // the pending retry keeps the duplicate-join guard
            } catch (RuntimeException e) {
                logger.warning("Could not schedule join retry for " + player.getName() + ": " + e);
            }
        } else {
            logger.warning("Join for " + player.getName() + " is still blocked by a quit marker after "
                + retries + " retries; kicking to avoid a half-initialized session");
        }
        try {
            ProcessSharedActions.kickPlayer(bukkitService, player,
                service.retrieveSingleMessage(player, MessageKey.ERROR));
        } finally {
            joining.remove(name);
        }
    }

    /**
     * Cancels pending join retries and releases every claimed name. Called on plugin disable so a
     * retry cancelled with its scheduling task cannot leave a name claimed for the JVM lifetime.
     */
    public void clearJoining() {
        for (CancellableTask retry : pendingRetries.values()) {
            try {
                retry.cancel();
            } catch (RuntimeException e) {
                logger.warning("Could not cancel pending join retry: " + e);
            }
        }
        pendingRetries.clear();
        joining.clear();
    }

    /** Runs one join after the duplicate-event guard has claimed the player. */
    private void processJoinInternal(Player player, String name) {
        // getAddress() is null if the player disconnected before this async task ran.
        InetSocketAddress address = player.getAddress();
        String ip = address == null ? null : address.getAddress().getHostAddress();
        PreJoinDialogService.PendingDialogState dialogState = preJoinDialogService.consumeSession(name);
        // Applied only after the proxy/premium/session checks below: a late perform.login wins over the kick.
        String pendingKick = dialogState.kickMessage();

        if (!validationService.fulfillsNameRestrictions(player)) {
            bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player,
                () -> player.kickPlayer(service.retrieveSingleMessage(player, MessageKey.NOT_OWNER_ERROR)));
            if (service.getProperty(RestrictionSettings.BAN_UNKNOWN_IP) && ip != null) {
                bukkitService.runOnGlobalRegion(() -> server.banIP(ip));
            }
            return;
        }

        if (service.getProperty(RestrictionSettings.UNRESTRICTED_NAMES).contains(name)) {
            return;
        }

        if (service.getProperty(RestrictionSettings.FORCE_SURVIVAL_MODE)
            && player.getGameMode() != GameMode.SURVIVAL
            && !service.hasPermission(player, PlayerStatePermission.BYPASS_FORCE_SURVIVAL)) {
            bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () -> player.setGameMode(GameMode.SURVIVAL));
        }
        if (service.getProperty(HooksSettings.DISABLE_SOCIAL_SPY)) {
            pluginHookService.setEssentialsSocialSpyStatus(player, false);
        }

        if (!validatePlayerCountForIp(player, ip)) {
            return;
        }

        // Single account lookup for the whole join: reused for the premium check and forced login.
        PlayerAuth auth = database.getAuth(name);

        // Earliest hook for integrations: before session lookups, premium bypass, limbo and prompts.
        if (handlePreAuthEvent(player, auth, name)) {
            return;
        }
        // The pre-auth event waits on the player's owning thread; a quit may have begun meanwhile.
        if (!player.isOnline() || ProcessSharedActions.isQuittingNormalized(name)) {
            return;
        }

        if (handleAuthState(player, auth, name, dialogState.registration())) {
            return;
        }

        // A proxy-initiated forceLoginFromProxy() may have already authenticated the player.
        if (playerCache.isAuthenticated(name)) {
            return;
        }

        // Apply the pre-join dialog cancel kick; if perform.login won, pendingKick is discarded.
        if (pendingKick != null) {
            ProcessSharedActions.kickPlayer(bukkitService, player, pendingKick);
            return;
        }

        // Read playerdata JSON here, off the main thread. The sync join callback below then reads
        // the cached snapshot instead of doing disk I/O while creating the limbo player.
        limboService.prepareLimboPlayer(player);
        processJoinSync(player, name, auth != null, dialogState);
    }

    /**
     * Applies the join decision based on the player's registration state.
     *
     * @return true if the join was fully handled and the caller must not continue
     */
    private boolean handleAuthState(Player player, PlayerAuth auth, String name,
                                    PreJoinDialogService.PendingRegistration pendingRegistration) {
        if (auth != null) {
            return handleRegisteredPlayer(player, auth, name);
        }
        if (premiumService.tryAutoRegister(player)) {
            return true;
        }
        if (pendingRegistration == null && floodgateService.canAutoRegister(player.getUniqueId())) {
            logger.info("The Bedrock player " + player.getName() + " has been automatically registered (Floodgate).");
            int length = Math.max(service.getProperty(SecuritySettings.MIN_PASSWORD_LENGTH),
                Math.min(24, service.getProperty(SecuritySettings.MAX_PASSWORD_LENGTH)));
            asyncRegister.register(RegistrationMethod.API_REGISTRATION,
                ApiPasswordRegisterParams.of(player, RandomStringUtils.generate(length), true));
            return true;
        }
        if (!service.getProperty(RegistrationSettings.FORCE) && pendingRegistration == null) {
            bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () -> {
                limboService.restorePendingOperator(player);
                welcomeMessageConfiguration.sendWelcomeMessage(player);
            });

            ProcessSharedActions.sendLoginMessageToProxy(bukkitService, bungeeSender, player);
            return true;
        }
        return false;
    }

    /**
     * Runs the branch for a registered player: inventory protection, Bedrock/premium auto-login,
     * proxy/session resumption and the limbo fallback.
     *
     * @return true if the join was fully handled and the caller must not continue
     */
    private boolean handleRegisteredPlayer(Player player, PlayerAuth auth, String name) {
        if (service.getProperty(PROTECT_INVENTORY_BEFORE_LOGIN)) {
            ProtectInventoryEvent ev = bukkitService.createAndCallEvent(
                isAsync -> new ProtectInventoryEvent(player, isAsync));
            if (ev.isCancelled()) {
                bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, player::updateInventory);
                fine(() -> "ProtectInventoryEvent has been cancelled for " + player.getName() + "...");
            }
        }

        // The UUID is stable for the whole join; resolve it once for the Floodgate and premium checks.
        UUID playerId = player.getUniqueId();

        // Bedrock players verified by Floodgate (Xbox account) — same idea as premium below
        if (floodgateService.canAutoLogin(playerId)) {
            logger.info("The Bedrock player " + player.getName() + " has been automatically logged in (Floodgate).");
            forceLoginAsync(player, false, auth);
            return true;
        }

        // Premium players are always verified by Mojang — skip the session mechanism entirely,
        // which would send a misleading SESSION_RECONNECTION message and run session commands.
        if (canBypassWithPremium(player, auth, playerId)) {
            // Behind a proxy the login is quiet and must not trigger a backend-side redirect.
            forceLoginAsync(player, bungeeSender.isEnabled(), auth);
            return true;
        }

        ProxySessionManager.ProxyLoginRequest proxyLoginRequest = proxySessionManager.consumeLoginRequest(name);
        // On validation failure (e.g. premium UUID mismatch after /freemium) fall through to session/limbo.
        if (proxyLoginRequest != null
            && proxyLoginRequestValidator.validate(player, proxyLoginRequest.verifiedPremiumUuid())) {
            if (!playerCache.isAuthenticated(name)) {
                // Quiet login (no BungeeCord redirect): a concurrent perform.login makes this a no-op.
                resumeSession(player, true, auth);
                logger.info("The user " + player.getName()
                    + " has been automatically logged in, as present in autologin queue.");
            }
            return true;
        }
        if (sessionService.canResumeSession(player)) {
            resumeSession(player, false, auth);
            return true;
        }
        return false;
    }

    /**
     * Fires {@link PlayerPreAuthEvent} on the player's owning thread and applies the listeners' decision,
     * waiting for them to finish. {@code auth != null} is the registered flag reported to listeners.
     *
     * @return true if a listener fully handled the join (forced login or skipped authentication)
     */
    private boolean handlePreAuthEvent(Player player, PlayerAuth auth, String name) {
        // Without a listener the event can neither force a login nor cancel the join, so skip the
        // main-thread hop (up to a tick of latency on every join) and the wait for it.
        if (PlayerPreAuthEvent.getHandlerList().getRegisteredListeners().length == 0) {
            return false;
        }
        final boolean registered = auth != null;
        final PlayerPreAuthEvent.Source source = bungeeSender.isEnabled()
            ? PlayerPreAuthEvent.Source.PROXY : PlayerPreAuthEvent.Source.JOIN;
        final CompletableFuture<PlayerPreAuthEvent> result = new CompletableFuture<>();

        // createAndCallEvent() would honor the configurable async flag; schedule explicitly instead.
        // The entity scheduler uses the player's region thread on Folia and the main thread on Bukkit/Paper.
        bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () -> {
            PlayerPreAuthEvent event = new PlayerPreAuthEvent(player, registered, source, false);
            try {
                bukkitService.callEvent(event);
            } catch (RuntimeException e) {
                // Bukkit logs and swallows listener exceptions; do the same so a faulty listener
                // cannot stall or abort the join.
                fine(() -> "PlayerPreAuthEvent listener failed for " + player.getName() + ": " + e);
            } finally {
                result.complete(event);
            }
        });

        PlayerPreAuthEvent event = null;
        try {
            // Safety net: fall back to the regular join if the scheduler drops the task instead of blocking.
            event = result.get(preAuthEventTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            fine(() -> "Timed out waiting for PlayerPreAuthEvent for " + player.getName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fine(() -> "Interrupted while waiting for PlayerPreAuthEvent for " + player.getName());
        } catch (ExecutionException e) {
            fine(() -> "Failed to dispatch PlayerPreAuthEvent for " + player.getName() + ": " + e.getCause());
        }
        if (event == null) {
            fine(() -> "PlayerPreAuthEvent could not be dispatched for " + player.getName()
                + "; continuing with the regular join");
            return false;
        }
        if (event.isForceLoginRequested()) {
            fine(() -> "PlayerPreAuthEvent: forced login requested for " + player.getName());
            bukkitService.runTaskOptionallyAsync(() -> performForcedLogin(player, auth, name));
            return true;
        }
        if (event.isCancelled()) {
            fine(() -> "PlayerPreAuthEvent cancelled for " + player.getName() + ", skipping authentication");
            // AuthMe leaves this player alone, so the OP flag revoked on join must be given back.
            bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player,
                () -> limboService.restorePendingOperator(player));
            return true;
        }
        return false;
    }

    /**
     * Applies a forced login requested by a {@link PlayerPreAuthEvent} listener, skipping password
     * and TOTP checks with the account already loaded for this join.
     * Online and authenticated guards keep the operation idempotent and safe if the player quit.
     */
    private void performForcedLogin(Player player, PlayerAuth auth, String name) {
        if (auth == null || !player.isOnline() || ProcessSharedActions.isQuittingNormalized(name)) {
            fine(() -> "PlayerPreAuthEvent: forced login skipped for quitting, offline or unregistered player "
                + player.getName());
            return;
        }
        if (playerCache.isAuthenticated(name)) {
            fine(() -> "PlayerPreAuthEvent: " + player.getName()
                + " is already authenticated, not logging in twice");
            return;
        }
        asynchronousLogin.performLogin(player, auth);
    }

    /**
     * Runs a passwordless login off the calling thread. All auto-login branches go through this
     * helper so they schedule exactly one continuation task.
     *
     * @param player the player to log in
     * @param fromProxy whether the login was initiated through the proxy (quiet, no redirect)
     * @param auth the registered account already read by this join, reused instead of a second lookup
     */
    private void forceLoginAsync(Player player, boolean fromProxy, PlayerAuth auth) {
        bukkitService.runTaskOptionallyAsync(fromProxy
            ? () -> asynchronousLogin.forceLoginFromProxy(player, auth)
            : () -> asynchronousLogin.forceLogin(player, auth));
    }

    /**
     * Resumes a session: announces it, runs the session commands and schedules the passwordless
     * login. Shared by the proxy and the regular session branch.
     *
     * @param player the player resuming a session
     * @param proxyInitiated whether the login was initiated through the proxy
     * @param auth the registered account already read by this join
     */
    private void resumeSession(Player player, boolean proxyInitiated, PlayerAuth auth) {
        service.send(player, MessageKey.SESSION_RECONNECTION);
        bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player,
            () -> commandManager.runCommandsOnSessionLogin(player));
        forceLoginAsync(player, proxyInitiated, auth);
    }

    private Runnable pickPendingAction(Player player, String name,
                                       PreJoinDialogService.PendingDialogState dialogState) {
        PreJoinDialogService.PendingRegistration pendingRegistration = dialogState.registration();
        if (pendingRegistration != null) {
            return () -> processPendingRegistration(player, pendingRegistration);
        }
        String pendingLoginPassword = dialogState.loginPassword();
        if (pendingLoginPassword != null) {
            return () -> asynchronousLogin.login(player, pendingLoginPassword);
        }
        String pendingRecoveryEmail = dialogState.recoveryEmail();
        if (pendingRecoveryEmail != null) {
            return () -> processPendingEmailRecovery(player, name, pendingRecoveryEmail);
        }
        if (dialogState.forceLogin()) {
            return () -> asynchronousLogin.forceLogin(player);
        }
        return null;
    }

    /**
     * Performs various operations in sync mode for an unauthenticated player (such as blindness effect and
     * limbo player creation).
     *
     * @param player the player to process
     * @param isAuthAvailable true if the player is registered, false otherwise
     */
    private void processJoinSync(Player player, String name, boolean isAuthAvailable,
                                 PreJoinDialogService.PendingDialogState dialogState) {
        int registrationTimeout = service.getProperty(
            isAuthAvailable ? RestrictionSettings.LOGIN_TIMEOUT : RestrictionSettings.REGISTER_TIMEOUT
        ) * TICKS_PER_SECOND;

        // Pick the pre-join dialog continuation up front: the scheduled task then captures a
        // single Runnable instead of all pending values.
        final Runnable pendingAction = pickPendingAction(player, name, dialogState);
        final boolean shouldSkipPostJoinDialog = dialogState.skipPostJoinDialog();

        bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () -> {
            // Guard: a proxy login, quit or duplicate join may have claimed the player since scheduling.
            // Reuse the lowercase snapshot instead of re-reading the player name on the server thread.
            if (!player.isOnline() || ProcessSharedActions.isQuittingNormalized(name)
                || playerCache.isAuthenticated(name) || limboService.hasLimboPlayer(player)) {
                return;
            }
            limboService.createLimboPlayer(player, isAuthAvailable);

            player.setNoDamageTicks(registrationTimeout);
            if (pluginHookService.isEssentialsAvailable() && service.getProperty(HooksSettings.USE_ESSENTIALS_MOTD)) {
                player.performCommand("motd");
            }
            if (service.getProperty(RegistrationSettings.APPLY_BLIND_EFFECT)) {
                int blindTimeOut = (registrationTimeout <= 0) ? 99999 : registrationTimeout;
                player.addPotionEffect(bukkitService.createBlindnessEffect(blindTimeOut));
            }
            commandManager.runCommandsOnJoin(player);

            // Pre-join dialog actions are mutually exclusive and all require the limbo created above.
            // Schedule one follow-up task for the action picked above.
            if (pendingAction != null) {
                bukkitService.runTaskOptionallyAsync(pendingAction);
                return;
            }

            if (!shouldSkipPostJoinDialog && hasPostJoinDialogPrerequisites(player, name)) {
                bukkitService.runTaskLater(player, () -> showPostJoinDialogIfNecessary(player, name, isAuthAvailable), 1L);
            }
        });
    }

    /** Shared dialog prerequisites, evaluated identically at scheduling and execution time. */
    private boolean hasPostJoinDialogPrerequisites(Player player, String name) {
        return !playerCache.isAuthenticated(name) && !ProcessSharedActions.isQuittingNormalized(name)
            && service.getProperty(RegistrationSettings.USE_DIALOG_UI)
            && dialogAdapter.isDialogSupported();
    }

    private void showPostJoinDialogIfNecessary(Player player, String name, boolean isAuthAvailable) {
        if (!player.isOnline() || !hasPostJoinDialogPrerequisites(player, name)) {
            return;
        }

        if (isAuthAvailable) {
            dialogAdapter.showLoginDialog(player, dialogWindowService.createLoginDialog(player));
        } else {
            RegistrationType registrationType = service.getProperty(RegistrationSettings.REGISTRATION_TYPE);
            RegisterSecondaryArgument secondArg = service.getProperty(RegistrationSettings.REGISTER_SECOND_ARGUMENT);
            dialogAdapter.showRegisterDialog(player,
                registrationType,
                secondArg,
                dialogWindowService.createRegisterDialog(player, registrationType, secondArg));
        }
        dialogStateService.markDialogOpen(player);
    }

    private void processPendingEmailRecovery(Player player, String name, String submittedEmail) {
        if (!emailService.hasAllInformation()) {
            ProcessSharedActions.kickPlayer(bukkitService, player, service.retrieveSingleMessage(player, MessageKey.INCOMPLETE_EMAIL_SETTINGS));
            return;
        }
        if (!validationService.validateEmail(submittedEmail)) {
            ProcessSharedActions.kickPlayer(bukkitService, player, service.retrieveSingleMessage(player, MessageKey.INVALID_EMAIL));
            return;
        }
        ch.jalu.datasourcecolumns.data.DataSourceValue<String> emailResult = database.getEmail(name);
        if (!emailResult.rowExists()) {
            ProcessSharedActions.kickPlayer(bukkitService, player, service.retrieveSingleMessage(player, MessageKey.USAGE_REGISTER));
            return;
        }
        String registeredEmail = emailResult.getValue();
        if (Utils.isEmailEmpty(registeredEmail) || !registeredEmail.equalsIgnoreCase(submittedEmail)) {
            ProcessSharedActions.kickPlayer(bukkitService, player, service.retrieveSingleMessage(player, MessageKey.INVALID_EMAIL));
            return;
        }
        if (recoveryCodeService.isRecoveryCodeNeeded()) {
            passwordRecoveryService.createAndSendRecoveryCode(player, registeredEmail);
        } else {
            passwordRecoveryService.generateAndSendNewPassword(player, registeredEmail);
        }
        // Player stays in limbo to use the recovery code or new password
    }

    private void processPendingRegistration(Player player, PreJoinDialogService.PendingRegistration pendingRegistration) {
        if (pendingRegistration.isEmailRegistration()) {
            asyncRegister.register(RegistrationMethod.EMAIL_REGISTRATION,
                EmailRegisterParams.of(player, pendingRegistration.primaryValue()));
        } else {
            asyncRegister.register(RegistrationMethod.PASSWORD_REGISTRATION,
                PasswordRegisterParams.of(player, pendingRegistration.primaryValue(), pendingRegistration.secondaryValue()));
        }
    }

    /**
     * Checks whether the maximum number of accounts has been exceeded for the given IP address (according to
     * settings and permissions). If this is the case, the player is kicked.
     *
     * @param player the player to verify
     * @param ip     the ip address of the player
     *
     * @return true if the verification is OK (no infraction), false if player has been kicked
     */
    private boolean validatePlayerCountForIp(Player player, String ip) {
        if (ip == null) {
            // Player already disconnected: no IP to count against and no one to kick.
            return true;
        }
        int maxPerIp = service.getProperty(RestrictionSettings.MAX_JOIN_PER_IP);
        if (maxPerIp > 0 && !ProcessSharedActions.isExemptFromIpLimit(service, player, ip)) {
            int count = 0;
            for (Player online : bukkitService.getOnlinePlayers()) {
                if (PlayerUtils.hasIp(online, ip) && ++count > maxPerIp) {
                    bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player,
                        () -> player.kickPlayer(service.retrieveSingleMessage(player, MessageKey.SAME_IP_ONLINE)));
                    return false;
                }
            }
        }
        return true;
    }

    private boolean canBypassWithPremium(Player player, PlayerAuth auth, UUID playerId) {
        if (!service.getProperty(PremiumSettings.ENABLE_PREMIUM) || auth == null) {
            return false;
        }
        String name = player.getName();
        if (!auth.isPremium()) {
            return tryFinalizePendingPremium(player, name, playerId);
        }

        if (playerId.version() == 4) {
            // UUID v4 = Mojang online UUID (online-mode or proxy forwarding): compare directly.
            // Security relies on the backend port only accepting proxy connections.
            return playerId.equals(auth.getPremiumUuid());
        }
        if (bungeeSender.isEnabled()) {
            // Behind a proxy, existing premium auto-login is validated via the signed perform.login.
            return false;
        }
        // UUID v3 = Bukkit offline UUID: require cryptographic session verification via PacketEvents.
        UUID verifiedUuid = premiumLoginVerifier.consumeVerifiedUuid(name);
        return verifiedUuid != null && verifiedUuid.equals(auth.getPremiumUuid());
    }

    /**
     * Completes a pending premium enrollment, if there is one, using the proof available on this
     * server: the connecting UUID for v4, a queued signed proxy login behind a proxy, or a verified
     * session UUID otherwise.
     *
     * @return true if the enrollment was finalized and the player can bypass authentication
     */
    private boolean tryFinalizePendingPremium(Player player, String name, UUID playerId) {
        if (playerId.version() == 4) {
            // Atomic gate prevents double-finalization with concurrent validate().
            return finalizeWithProof(player, name, pendingPremiumCache.removePending(name), playerId);
        } else if (bungeeSender.isEnabled()) {
            return finalizePremiumFromProxy(player, name);
        }
        // No proxy: require cryptographic session verification via PacketEvents.
        UUID pendingUuid = pendingPremiumCache.getPendingUuid(name);
        if (pendingUuid == null) {
            return false;
        }
        UUID verified = premiumLoginVerifier.consumeVerifiedUuid(name);
        pendingPremiumCache.removePending(name);
        return finalizeWithProof(player, name, pendingUuid, verified);
    }

    /** Finalizes a pending enrollment from a queued signed perform.login behind a proxy. */
    private boolean finalizePremiumFromProxy(Player player, String name) {
        // A proxy keeps the backend UUID on the offline v3 value, so getUniqueId() is not proof of
        // identity: the signed perform.login carries the verified Mojang UUID. Otherwise defer to it.
        ProxySessionManager.ProxyLoginRequest queued = proxySessionManager.getLoginRequest(name);
        UUID verified = queued == null ? null : queued.verifiedPremiumUuid();
        if (verified == null) {
            logger.debug(() -> "canBypassWithPremium[v3/proxy]: " + name
                + " has a pending premium enrollment but no queued verified UUID yet; deferring to perform.login");
            return false;
        }
        // removePending is the atomic gate shared with ProxyLoginRequestValidator: a concurrent
        // perform.login may have consumed it already, in which case that path wins.
        UUID pendingUuid = pendingPremiumCache.removePending(name);
        if (pendingUuid == null) {
            logger.debug(() -> "canBypassWithPremium[v3/proxy]: pending entry for " + name
                + " already consumed (concurrent perform.login); deferring");
            return false;
        }
        if (verified.equals(pendingUuid)) {
            logger.info("canBypassWithPremium[v3/proxy]: finalizing pending premium for " + name
                + " from queued perform.login (verified=" + verified + ")");
        } else {
            logger.warning("canBypassWithPremium[v3/proxy]: verified UUID " + verified
                + " does not match pending UUID " + pendingUuid + " for " + name + "; failing enrollment");
        }
        return finalizeWithProof(player, name, pendingUuid, verified);
    }

    /** Applies the shared finalize-or-fail outcome once a pending entry and a proof are available. */
    private boolean finalizeWithProof(Player player, String name, UUID pendingUuid, UUID verified) {
        if (pendingUuid == null) {
            return false;
        }
        if (verified != null && verified.equals(pendingUuid)) {
            premiumService.finalizePendingPremium(player, verified);
            return true;
        }
        // Notifies the proxy and the player that the pending premium enrollment failed.
        bungeeSender.sendPremiumUnset(name);
        service.send(player, MessageKey.PREMIUM_PENDING_FAIL);
        return false;
    }

}
