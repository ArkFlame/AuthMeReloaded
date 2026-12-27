package fr.xephi.authme.listener.packetevents;

import ch.jalu.injector.annotations.NoFieldScan;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.platform.PacketInterceptionAdapter;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.PendingPremiumCache;
import fr.xephi.authme.service.PremiumLoginVerifier;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.PremiumSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;

import javax.inject.Inject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@NoFieldScan
public class PacketEventsService implements SettingsDependent {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(PacketEventsService.class);

    private volatile boolean protectInvBeforeLogin;
    private volatile boolean denyTabCompleteBeforeLogin;
    private volatile boolean enablePremium;
    private volatile boolean bungeecordEnabled;
    // Environment probes are expensive (reflection/config/plugin manager) and do not change at runtime.
    // Cached lazily so a concurrent setup/disable race cannot leave a half-initialized value visible.
    private volatile Boolean cachedPacketEventsAvailable;
    private volatile Boolean cachedOnlineMode;
    private volatile Boolean cachedProxyForwarding;
    private final AtomicBoolean inventoryProtectionRegistered = new AtomicBoolean();
    private final AtomicBoolean tabCompleteBlockRegistered = new AtomicBoolean();
    private final AtomicBoolean premiumVerificationRegistered = new AtomicBoolean();

    private final BukkitService bukkitService;
    private final PlayerCache playerCache;
    private final DataSource dataSource;
    private final PacketInterceptionAdapter packetInterceptionAdapter;
    private final PremiumLoginVerifier premiumLoginVerifier;
    private final PendingPremiumCache pendingPremiumCache;

    @Inject
    PacketEventsService(Settings settings, BukkitService bukkitService, PlayerCache playerCache,
                        DataSource dataSource, PacketInterceptionAdapter packetInterceptionAdapter,
                        PremiumLoginVerifier premiumLoginVerifier, PendingPremiumCache pendingPremiumCache) {
        this.bukkitService = bukkitService;
        this.playerCache = playerCache;
        this.dataSource = dataSource;
        this.packetInterceptionAdapter = packetInterceptionAdapter;
        this.premiumLoginVerifier = premiumLoginVerifier;
        this.pendingPremiumCache = pendingPremiumCache;
        reload(settings);
    }

    /**
     * Sets up the PacketEvents packet listeners.
     */
    public void setup() {
        Server server = Bukkit.getServer();
        // setup() can be triggered while the server is shutting down; do not probe a null server.
        if (server == null) {
            return;
        }
        boolean isProxyMode = bungeecordEnabled || proxyForwardingEnabled();
        boolean needsPremiumPacketVerification = enablePremium
            && !serverOnlineMode(server)
            && !isProxyMode;

        if (!packetEventsAvailable()) {
            if (protectInvBeforeLogin) {
                logger.warning("WARNING! The protectInventory feature requires PacketEvents! Disabling it...");
            }
            if (denyTabCompleteBeforeLogin) {
                logger.warning("WARNING! The denyTabComplete feature requires PacketEvents! Disabling it...");
            }
            if (needsPremiumPacketVerification) {
                logger.warning("WARNING! Premium bypass requires the PacketEvents plugin for session "
                    + "verification! Premium auto-login is disabled until PacketEvents is installed.");
            }
            return;
        }

        // Snapshot players and hit the database before locking: a DB stall must not block
        // concurrent reload/setup/disable calls that only touch registration flags.
        List<Player> unauthenticatedPlayers = new ArrayList<>();
        if (protectInvBeforeLogin && !inventoryProtectionRegistered.get()) {
            Collection<Player> onlinePlayers = bukkitService.getOnlinePlayers();
            if (onlinePlayers != null) {
                for (Player player : onlinePlayers) {
                    String name = player.getName();
                    if (!playerCache.isAuthenticated(name) && dataSource.isAuthAvailable(name)) {
                        unauthenticatedPlayers.add(player);
                    }
                }
            }
        }

        boolean sendBlankPackets;
        synchronized (this) {
            if (protectInvBeforeLogin) {
                sendBlankPackets = registerOnce(inventoryProtectionRegistered,
                    () -> packetInterceptionAdapter.registerInventoryProtection(playerCache, dataSource));
            } else {
                unregister(inventoryProtectionRegistered, packetInterceptionAdapter::unregisterInventoryProtection);
                sendBlankPackets = false;
            }

            if (denyTabCompleteBeforeLogin) {
                registerOnce(tabCompleteBlockRegistered,
                    () -> packetInterceptionAdapter.registerTabCompleteBlock(playerCache));
            } else {
                unregister(tabCompleteBlockRegistered, packetInterceptionAdapter::unregisterTabCompleteBlock);
            }

            if (needsPremiumPacketVerification) {
                registerOnce(premiumVerificationRegistered, () -> packetInterceptionAdapter.registerPremiumVerification(
                    dataSource, premiumLoginVerifier, pendingPremiumCache, bukkitService));
            } else {
                unregister(premiumVerificationRegistered, packetInterceptionAdapter::unregisterPremiumVerification);
            }
        }

        // Third-party packet calls stay outside the lock as well.
        if (sendBlankPackets) {
            for (Player player : unauthenticatedPlayers) {
                packetInterceptionAdapter.sendBlankInventoryPacket(player);
            }
        }
    }

    /**
     * Stops all PacketEvents-based features.
     */
    public synchronized void disable() {
        unregister(inventoryProtectionRegistered, packetInterceptionAdapter::unregisterInventoryProtection);
        unregister(tabCompleteBlockRegistered, packetInterceptionAdapter::unregisterTabCompleteBlock);
        unregister(premiumVerificationRegistered, packetInterceptionAdapter::unregisterPremiumVerification);
    }

    /** Claims the registration slot atomically so concurrent reload/setup calls cannot register twice. */
    private boolean registerOnce(AtomicBoolean registered, Runnable action) {
        if (!registered.compareAndSet(false, true)) {
            return false;
        }
        try {
            action.run();
        } catch (LinkageError e) {
            registered.set(false);
            logger.warning("Incompatible PacketEvents version, feature disabled: " + e);
            return false;
        } catch (RuntimeException e) {
            registered.set(false);
            throw e;
        }
        return true;
    }

    /** Unregisters a feature only if it is currently registered, preserving the previous flag state on failure. */
    private static void unregister(AtomicBoolean registered, Runnable action) {
        if (registered.compareAndSet(true, false)) {
            try {
                action.run();
            } catch (RuntimeException e) {
                registered.set(true);
                throw e;
            }
        }
    }

    private boolean packetEventsAvailable() {
        Boolean cached = cachedPacketEventsAvailable;
        if (cached == null) {
            PluginManager pluginManager = Bukkit.getPluginManager();
            cached = pluginManager != null && pluginManager.isPluginEnabled("packetevents");
            cachedPacketEventsAvailable = cached;
        }
        return cached;
    }

    private boolean serverOnlineMode(Server server) {
        Boolean cached = cachedOnlineMode;
        if (cached == null) {
            // Treat a missing server (shutdown) as online so premium verification is not enabled by accident.
            cached = server == null || server.getOnlineMode();
            cachedOnlineMode = cached;
        }
        return cached;
    }

    private boolean proxyForwardingEnabled() {
        Boolean cached = cachedProxyForwarding;
        if (cached == null) {
            cached = packetInterceptionAdapter.isProxyForwardingEnabled();
            cachedProxyForwarding = cached;
        }
        return cached;
    }

    /**
     * Sends a blank inventory packet to the given player.
     *
     * @param player the player to send the blank inventory to
     */
    public void sendBlankInventoryPacket(Player player) {
        if (inventoryProtectionRegistered.get()) {
            packetInterceptionAdapter.sendBlankInventoryPacket(player);
        }
    }

    @Override
    public void reload(Settings settings) {
        boolean oldProtectInventory = this.protectInvBeforeLogin;
        boolean protectInventory = settings.getProperty(RestrictionSettings.PROTECT_INVENTORY_BEFORE_LOGIN);
        boolean denyTabComplete = settings.getProperty(RestrictionSettings.DENY_TABCOMPLETE_BEFORE_LOGIN);
        boolean premium = settings.getProperty(PremiumSettings.ENABLE_PREMIUM);
        boolean bungee = settings.getProperty(HooksSettings.BUNGEECORD);

        boolean restoreInventories;
        synchronized (this) {
            this.protectInvBeforeLogin = protectInventory;
            this.denyTabCompleteBeforeLogin = denyTabComplete;
            this.enablePremium = premium;
            this.bungeecordEnabled = bungee;

            // If inventory protection was on and is now disabled, unregister it before restoring inventories
            restoreInventories = oldProtectInventory && !protectInventory && inventoryProtectionRegistered.get();
            if (restoreInventories) {
                unregister(inventoryProtectionRegistered, packetInterceptionAdapter::unregisterInventoryProtection);
            }
        }

        // Player iteration stays outside the lock so setup() can read the database concurrently.
        if (restoreInventories) {
            Collection<Player> onlinePlayers = bukkitService.getOnlinePlayers();
            if (onlinePlayers != null) {
                for (Player onlinePlayer : onlinePlayers) {
                    if (!playerCache.isAuthenticated(onlinePlayer.getName())) {
                        onlinePlayer.updateInventory();
                    }
                }
            }
        }
        setup();
    }
}
