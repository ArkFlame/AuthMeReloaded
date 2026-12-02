package fr.xephi.authme.service.bungeecord;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteStreams;
import fr.xephi.authme.AuthMe;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.process.Management;
import fr.xephi.authme.proxy.ProxyMessageType;
import fr.xephi.authme.proxy.ProxySharedSecretValidator;
import fr.xephi.authme.security.HashUtils;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.ProxyLoginRequestValidator;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.PremiumSettings;
import fr.xephi.authme.util.UuidUtils;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.plugin.messaging.PluginMessageListener;

import javax.inject.Inject;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

public class BungeeReceiver implements PluginMessageListener, SettingsDependent {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(BungeeReceiver.class);

    private final AuthMe plugin;
    private final BukkitService bukkitService;
    private final ProxySessionManager proxySessionManager;
    private final Management management;
    private final BungeeSender bungeeSender;
    private final DataSource dataSource;
    private final ProxyLoginRequestValidator proxyLoginRequestValidator;

    private static final long MAX_AGE_MILLIS = 30_000L;
    private static final long REJECTION_LOG_INTERVAL_MILLIS = 1_000L;
    // Signed perform.login messages can be replayed within MAX_AGE_MILLIS. Remember recently accepted
    // signatures slightly longer than that window and bound the map so hostile traffic cannot grow it.
    static final long REPLAY_WINDOW_MILLIS = MAX_AGE_MILLIS + 5_000L;
    static final int MAX_RECENT_HMAC_KEYS = 256;

    // Avoid cloning values() and wrapping an Optional on every incoming plugin message.
    private static final Map<String, ProxyMessageType> MESSAGE_TYPES_BY_ID = createMessageTypeMap();

    private static Map<String, ProxyMessageType> createMessageTypeMap() {
        Map<String, ProxyMessageType> map = new HashMap<>();
        for (ProxyMessageType type : ProxyMessageType.values()) {
            map.put(type.getId(), type);
        }
        return Collections.unmodifiableMap(map);
    }

    private volatile boolean isEnabled;
    private volatile boolean premiumEnabled;
    private volatile String proxySharedSecret;
    private boolean channelRegistered;
    // Clients can send on this channel too: at most one premium-list query runs at a time
    private final AtomicBoolean premiumListInFlight = new AtomicBoolean();
    /** Minimum time between two premium-list queries triggered by proxy.started (unsigned, client-reachable). */
    static final long PREMIUM_LIST_MIN_INTERVAL_MILLIS = 10_000L;
    private final AtomicLong nextPremiumListAllowedAt = new AtomicLong();
    private volatile long lastRejectionLogMillis;

    // Insertion-ordered so eviction drops the oldest accepted signature. Guarded by itself.
    private final Map<String, Long> recentHmacKeys = new LinkedHashMap<>();
    private final LongSupplier clockMillis;

    @Inject
    BungeeReceiver(AuthMe plugin, BukkitService bukkitService, ProxySessionManager proxySessionManager,
                   Management management, BungeeSender bungeeSender, DataSource dataSource,
                   ProxyLoginRequestValidator proxyLoginRequestValidator, Settings settings) {
        this(plugin, bukkitService, proxySessionManager, management, bungeeSender, dataSource,
            proxyLoginRequestValidator, settings, System::currentTimeMillis);
    }

    /** Test seam so replay-window expiry can be exercised without sleeping. */
    BungeeReceiver(AuthMe plugin, BukkitService bukkitService, ProxySessionManager proxySessionManager,
                   Management management, BungeeSender bungeeSender, DataSource dataSource,
                   ProxyLoginRequestValidator proxyLoginRequestValidator, Settings settings,
                   LongSupplier clockMillis) {
        this.plugin = plugin;
        this.bukkitService = bukkitService;
        this.proxySessionManager = proxySessionManager;
        this.management = management;
        this.bungeeSender = bungeeSender;
        this.dataSource = dataSource;
        this.proxyLoginRequestValidator = proxyLoginRequestValidator;
        this.clockMillis = clockMillis;
        reload(settings);
    }

    @Override
    public void reload(Settings settings) {
        this.proxySharedSecret = settings.getProperty(HooksSettings.PROXY_SHARED_SECRET);
        this.isEnabled = settings.getProperty(HooksSettings.BUNGEECORD);
        this.premiumEnabled = settings.getProperty(PremiumSettings.ENABLE_PREMIUM);
        final Messenger messenger = plugin.getServer().getMessenger();
        if (messenger == null) {
            return;
        }
        // Track our own registration rather than querying the channel: other listeners
        // (e.g. the Paper configuration-phase receiver) may register the same channel.
        if (this.isEnabled && !channelRegistered) {
            messenger.registerIncomingPluginChannel(plugin, ProxyMessageType.CHANNEL, this);
            channelRegistered = true;
        } else if (!this.isEnabled && channelRegistered) {
            messenger.unregisterIncomingPluginChannel(plugin, ProxyMessageType.CHANNEL, this);
            channelRegistered = false;
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] data) {
        if (!isEnabled || !channel.equals(ProxyMessageType.CHANNEL)) {
            return;
        }

        ByteArrayDataInput in = ByteStreams.newDataInput(data);
        String typeId = readField(in, "Received malformed AuthMe plugin message on authme:main");
        if (typeId == null) {
            return;
        }

        ProxyMessageType messageType = MESSAGE_TYPES_BY_ID.get(typeId);
        if (messageType == null) {
            logger.debug("Received unsupported AuthMe plugin message type: {0}", typeId);
            return;
        }

        String argument = readField(in, null);
        if (argument == null) {
            warnThrottled("Received invalid AuthMe plugin message of type " + messageType.name()
                + ": argument is missing!");
            return;
        }

        if (messageType == ProxyMessageType.PROXY_STARTED) {
            logger.info("Proxy plugin '" + sanitizeForLog(argument) + "' has started and registered the authme:main channel");
            // proxy.started is unsigned and any client can send it: at most one premium-list query per interval
            if (!premiumListInFlight.compareAndSet(false, true)) {
                return;
            }
            if (!claimPremiumListSlot()) {
                premiumListInFlight.set(false);
                logger.debug("Ignored proxy.started: premium list was sent within the last {0} ms",
                    PREMIUM_LIST_MIN_INTERVAL_MILLIS);
                return;
            }
            bukkitService.runTaskAsynchronously(() -> {
                // Always send the list, even when it is empty: an empty list is authoritative and
                // lets the proxy replace a stale premium cache. With premium disabled, stored
                // premium names must not reach the proxy, or it keeps verifying those players.
                List<String> premiumNames;
                try {
                    premiumNames = premiumEnabled ? dataSource.getPremiumUsernames() : Collections.<String>emptyList();
                } finally {
                    premiumListInFlight.set(false);
                }
                bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(
                    () -> sendPremiumList(player, argument, premiumNames));
            });
        } else if (messageType == ProxyMessageType.PERFORM_LOGIN) {
            VerifiedProxyLogin verified = parseAndVerifyPerformLogin(in, argument);
            if (verified != null) {
                performLogin(verified.name, verified.verifiedPremiumUuid);
            }
        }
    }

    /** Reserves the next premium-list slot if the interval since the last one has passed. */
    private boolean claimPremiumListSlot() {
        long now = clockMillis.getAsLong();
        long allowedAt = nextPremiumListAllowedAt.get();
        return now >= allowedAt && nextPremiumListAllowedAt.compareAndSet(allowedAt, now + PREMIUM_LIST_MIN_INTERVAL_MILLIS);
    }

    private void sendPremiumList(Player player, String proxyName, List<String> premiumNames) {
        // Re-fetch a carrier at send-time: the original player may have gone offline
        // during the async DB query. Fall back to the triggering player so the list
        // still goes out when no fully-joined player exists yet (first join during
        // the login phase) or the single online player disconnected mid-query.
        Player carrier = player;
        for (Player online : bukkitService.getOnlinePlayers()) {
            carrier = online;
            break;
        }
        if (carrier == null) {
            logger.warning("Cannot send premium list to proxy '" + sanitizeForLog(proxyName)
                + "': no online player available as carrier.");
            return;
        }
        bungeeSender.sendPremiumList(carrier, premiumNames);
        logger.info("Sent premium list (" + premiumNames.size() + " player(s)) to proxy '"
            + sanitizeForLog(proxyName) + "'");
    }

    /**
     * Reads a UTF field from a plugin message, optionally logging a warning when the field is absent.
     *
     * @param in the data input
     * @param missingFieldWarning warning to log if the field cannot be read, or {@code null} to log nothing
     * @return the field value, or {@code null} if it was missing
     */
    private String readField(ByteArrayDataInput in, String missingFieldWarning) {
        try {
            return in.readUTF();
        } catch (IllegalStateException e) {
            if (missingFieldWarning != null) {
                warnThrottled(missingFieldWarning);
            }
            return null;
        }
    }

    /**
     * Parses and HMAC-verifies the remainder of a {@code perform.login} message (everything after the
     * player-name argument).
     *
     * @param in the data input positioned right after the player-name argument
     * @param playerName the player-name argument that was already read
     * @return the verified login data, or {@code null} if the message was malformed or failed verification
     */
    private VerifiedProxyLogin parseAndVerifyPerformLogin(ByteArrayDataInput in, String playerName) {
        long timestamp;
        String uuidOrHmac;
        UUID premiumUuid;
        try {
            timestamp = in.readLong();
            uuidOrHmac = in.readUTF();
            premiumUuid = UuidUtils.parseUuidSafely(uuidOrHmac);
        } catch (IllegalStateException e) {
            warnThrottled("Received perform.login without HMAC — update your proxy plugin");
            return null;
        }
        String hmac = uuidOrHmac;
        if (premiumUuid != null || uuidOrHmac.isEmpty()) {
            try {
                hmac = in.readUTF();
            } catch (IllegalStateException e) {
                // HMAC was concatenated into uuidOrHmac; keep using it as the HMAC.
            }
        }
        if (!verifyHmac(playerName, timestamp, premiumUuid, hmac)) {
            return null;
        }
        if (!recordAndCheckReplay(playerName, timestamp, hmac)) {
            warnThrottled("Rejected perform.login for " + sanitizeForLog(playerName)
                + ": replayed or replay cache full");
            return null;
        }
        return new VerifiedProxyLogin(playerName, premiumUuid);
    }

    /**
     * Validates and queues a {@code perform.login} received during Paper/Folia's connection
     * configuration phase, when the player does not yet exist as a {@link Player}. Queuing it in the
     * {@link ProxySessionManager} lets the blocking pre-join login dialog be skipped (and
     * {@code processJoin} auto-login the player) instead of waiting for the post-join
     * {@code perform.login}, which arrives only after the configuration phase has completed.
     *
     * @param data the raw plugin-message payload
     * @return the normalized player name if this was a valid {@code perform.login}, otherwise {@code null}
     */
    public String handleConfigPhasePerformLogin(byte[] data) {
        if (!isEnabled) {
            return null;
        }
        ByteArrayDataInput in = ByteStreams.newDataInput(data);
        String typeId = readField(in, null);
        if (typeId == null || !ProxyMessageType.PERFORM_LOGIN.getId().equals(typeId)) {
            return null;
        }
        String argument = readField(in, null);
        if (argument == null) {
            return null;
        }
        VerifiedProxyLogin verified = parseAndVerifyPerformLogin(in, argument);
        if (verified == null) {
            return null;
        }
        // Fail closed: a premium UUID the validator does not accept is not queued; the post-join
        // perform.login is still validated in full.
        if (verified.verifiedPremiumUuid != null
            && !proxyLoginRequestValidator.validateConfigPhase(verified.name, verified.verifiedPremiumUuid)) {
            logger.debug("Config-phase perform.login rejected: premium UUID not verified for {0}", verified.name);
            return null;
        }
        proxySessionManager.processProxySessionMessage(verified.name, verified.verifiedPremiumUuid);
        logger.debug("Config-phase perform.login validated and queued for {0}", verified.name);
        return verified.name.toLowerCase(Locale.ROOT);
    }

    private boolean verifyHmac(String playerName, long timestamp, UUID verifiedPremiumUuid, String providedHmac) {
        String rejectionReason;
        String secretProblem = ProxySharedSecretValidator.findProblem(proxySharedSecret);
        if (secretProblem != null) {
            // Fail closed: a missing, placeholder or weak secret must never authorise a login.
            rejectionReason = "Hooks.proxySharedSecret " + secretProblem
                + " — set the same secret on all backend servers and the proxy";
        } else if (Math.abs(clockMillis.getAsLong() - timestamp) > MAX_AGE_MILLIS) {
            rejectionReason = "message has expired";
        } else {
            String expectedHmac = HashUtils.hmacSha256(proxySharedSecret,
                playerName + ":" + timestamp + ":" + (verifiedPremiumUuid == null ? "" : verifiedPremiumUuid));
            if (HashUtils.isEqual(expectedHmac, providedHmac)) {
                return true;
            }
            rejectionReason = "invalid HMAC";
        }
        warnThrottled("Rejected perform.login for " + sanitizeForLog(playerName) + ": " + rejectionReason);
        return false;
    }

    /** Any client can send these messages: warn at most once per interval and keep the rest at debug level. */
    private void warnThrottled(String message) {
        long now = clockMillis.getAsLong();
        if (now - lastRejectionLogMillis >= REJECTION_LOG_INTERVAL_MILLIS) {
            lastRejectionLogMillis = now;
            logger.warning(message);
        } else {
            logger.debug(message);
        }
    }

    /**
     * Records an accepted HMAC signature and reports whether it is fresh. A second identical
     * {@code perform.login} (same name, timestamp and HMAC) inside the window is a replay.
     *
     * @return {@code true} for the first sighting, {@code false} for a replay within the window
     */
    boolean recordAndCheckReplay(String playerName, long timestamp, String hmac) {
        String key = playerName + '\u0000' + timestamp + '\u0000' + hmac;
        long now = clockMillis.getAsLong();
        synchronized (recentHmacKeys) {
            recentHmacKeys.values().removeIf(seenAt -> now - seenAt > REPLAY_WINDOW_MILLIS);
            Long seenAt = recentHmacKeys.get(key);
            if (seenAt != null) {
                return false;
            }
            // Fail closed: evicting a signature that is still inside the window would let a captured
            // message replay once the cache overflows. Only authentic signed messages reach this map.
            if (recentHmacKeys.size() >= MAX_RECENT_HMAC_KEYS) {
                return false;
            }
            recentHmacKeys.put(key, now);
            return true;
        }
    }

    /** Number of signatures currently remembered; bounded by {@link #MAX_RECENT_HMAC_KEYS}. */
    int recentHmacKeyCount() {
        synchronized (recentHmacKeys) {
            return recentHmacKeys.size();
        }
    }

    /** Replaces control characters and caps the length of client-supplied text before it is logged. */
    public static String sanitizeForLog(String text) {
        int length = Math.min(text.length(), 32);
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            char c = text.charAt(i);
            sb.append(c < 0x20 || c == 0x7f ? '?' : c);
        }
        return sb.toString();
    }

    private void performLogin(String name, UUID verifiedPremiumUuid) {
        logger.debug("Received perform.login request for {0}", name);
        // Always queue in the proxy session manager so processJoin can consume it even when
        // the player is already online (PlayerJoinEvent fires before ServerSwitchEvent on the
        // proxy, so processJoin may run before perform.login arrives at this backend).
        proxySessionManager.processProxySessionMessage(name, verifiedPremiumUuid);
        Player player = bukkitService.getPlayerExact(name);
        logger.debug("performLogin: {0} verifiedPremiumUuid={1} playerOnline={2}", name, verifiedPremiumUuid,
            player != null && player.isOnline());
        if (player == null || !player.isOnline()) {
            logger.debug("{0} is not yet online; queued for auto-login when they connect.", name);
            return;
        }
        if (verifiedPremiumUuid == null) {
            completeProxyLogin(player);
            return;
        }
        bukkitService.runTaskAsynchronously(() -> {
            if (!proxyLoginRequestValidator.validate(player, verifiedPremiumUuid)) {
                logger.debug("performLogin: validate() rejected/deferred {0}; removing queued login request", name);
                proxySessionManager.removeLoginRequest(name);
                return;
            }
            logger.debug("{0} premium login accepted by validate(); completing proxy login", name);
            bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () -> {
                if (player.isOnline()) {
                    completeProxyLogin(player);
                }
            });
        });
    }

    private void completeProxyLogin(Player player) {
        // Player is already online: also drive the login directly in case processJoin
        // has already run past the proxy-session check and created a limbo player.
        proxySessionManager.removeLoginRequest(player.getName());
        management.forceLoginFromProxy(player);
        logger.debug("Sending auto-login ACK for {0}", player.getName());
        bungeeSender.sendAuthMeBungeecordMessage(player, ProxyMessageType.PERFORM_LOGIN_ACK);
        logger.info(player.getName() + " has been automatically logged in via proxy request.");
    }

    /**
     * Holder for a validated {@code perform.login}: the player name and the proxy-verified premium UUID
     * (or {@code null} if the player is not a verified premium player).
     */
    private static final class VerifiedProxyLogin {

        private final String name;
        private final UUID verifiedPremiumUuid;

        private VerifiedProxyLogin(String name, UUID verifiedPremiumUuid) {
            this.name = name;
            this.verifiedPremiumUuid = verifiedPremiumUuid;
        }
    }

}
