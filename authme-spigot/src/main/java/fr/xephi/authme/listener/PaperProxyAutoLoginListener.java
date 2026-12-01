package fr.xephi.authme.listener;

import com.destroystokyo.paper.profile.PlayerProfile;
import fr.xephi.authme.AuthMe;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.platform.AbstractPaperPlatformAdapter;
import fr.xephi.authme.platform.TeleportAdapter;
import fr.xephi.authme.platform.VelocityForwardingAccess;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.bungeecord.BungeeReceiver;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.connection.PlayerConnection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.plugin.messaging.PluginMessageListener;

import javax.inject.Inject;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Receives proxy {@code perform.login} messages that arrive during Paper/Folia's connection
 * configuration phase — before the connecting player exists as a {@link Player} — and uses them to
 * dismiss the blocking pre-join login dialog. This lets an already-authenticated player who switches
 * back to an auth server be auto-logged in instead of being prompted to log in again.
 *
 * <p>The standard {@link BungeeReceiver} only handles play-phase messages (its listener callback
 * requires a {@link Player}). This listener implements the configuration-phase overload of
 * {@code PluginMessageListener.onPluginMessageReceived(String, PlayerConnection, byte[])}, which is
 * the only point at which the proxy signal can reach the backend before the dialog decision is made
 * (the post-join {@code perform.login} arrives only after the configuration phase completes).
 */
public class PaperProxyAutoLoginListener implements Listener, PluginMessageListener, SettingsDependent {

    private static final String AUTHME_CHANNEL = "authme:main";

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(PaperProxyAutoLoginListener.class);
    private final AuthMe plugin;
    private final BungeeReceiver bungeeReceiver;
    private final PreJoinDialogService preJoinDialogService;
    private final AbstractPaperPlatformAdapter teleportAdapter;

    // Written by reload()/shutdown() on the main thread, read when the proxy message arrives on the netty thread
    private volatile boolean enabled;
    private volatile boolean channelRegistered;
    private final AtomicBoolean closed = new AtomicBoolean();

    @Inject
    PaperProxyAutoLoginListener(AuthMe plugin, BungeeReceiver bungeeReceiver,
                                PreJoinDialogService preJoinDialogService, TeleportAdapter teleportAdapter,
                                Settings settings) {
        this.plugin = plugin;
        this.bungeeReceiver = bungeeReceiver;
        this.preJoinDialogService = preJoinDialogService;
        this.teleportAdapter = teleportAdapter instanceof AbstractPaperPlatformAdapter paperAdapter
            ? paperAdapter : null;
        reload(settings);
    }

    @Override
    public void reload(Settings settings) {
        // A reload after disable must not re-open a channel that shutdown already released.
        if (closed.get()) {
            return;
        }
        this.enabled = settings.getProperty(HooksSettings.BUNGEECORD);
        if (enabled == channelRegistered) {
            return;
        }
        Messenger messenger = plugin.getServer().getMessenger();
        if (messenger == null) {
            return;
        }
        if (enabled) {
            messenger.registerIncomingPluginChannel(plugin, AUTHME_CHANNEL, this);
        } else {
            messenger.unregisterIncomingPluginChannel(plugin, AUTHME_CHANNEL, this);
        }
        channelRegistered = enabled;
    }

    /** Releases the plugin channel at most once, even if disable is signalled repeatedly. */
    void shutdown() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        // AuthMe.onDisable() owns logger cleanup: it clears the factory after the final disable line.
        if (teleportAdapter != null) {
            teleportAdapter.shutdown();
        }
        enabled = false;
        if (channelRegistered) {
            Messenger messenger = plugin.getServer().getMessenger();
            if (messenger != null) {
                messenger.unregisterIncomingPluginChannel(plugin, AUTHME_CHANNEL, this);
            }
            channelRegistered = false;
        }
    }

    /** Bukkit may disable/reload the plugin without a settings reload, so release the channel here too. */
    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin() == plugin) {
            // Disable/reload may swap ViaVersion's classloader; drop its cached reflective handles
            // so a later probe re-resolves them instead of reusing detached Methods.
            ViaVersionSupport.reset();
            VelocityForwardingAccess.reset();
            shutdown();
        }
    }

    /** Drops the pending async teleport of a quitting player so its future stops holding Player/Location. */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (teleportAdapter != null) {
            teleportAdapter.onPlayerQuit(event.getPlayer());
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        // Play-phase messages are handled by BungeeReceiver
    }

    /**
     * Handles AuthMe messages that arrive while the player is still in the configuration phase.
     */
    @Override
    public void onPluginMessageReceived(String channel, PlayerConnection connection, byte[] message) {
        if (!enabled || !AUTHME_CHANNEL.equals(channel) || message == null || message.length == 0
            || !(connection instanceof PlayerConfigurationConnection configurationConnection)) {
            return;
        }
        String name = bungeeReceiver.handleConfigPhasePerformLogin(message);
        if (name == null) {
            return;
        }
        // The signed message carries the proxy-asserted name. Bind it to the profile of the
        // connection that is actually being configured so a valid message cannot approve a
        // different player's dialog.
        PlayerProfile profile = configurationConnection.getProfile();
        String profileName = profile == null ? null : profile.getName();
        if (profileName == null || !profileName.equalsIgnoreCase(name)) {
            logger.warning("Rejected proxy perform.login for '" + BungeeReceiver.sanitizeForLog(name)
                + "': does not match connecting profile '"
                + BungeeReceiver.sanitizeForLog(String.valueOf(profileName)) + "'");
            return;
        }
        // Dismiss an already-shown dialog; otherwise the queued proxy session makes
        // shouldSkipDialogs() skip it (PaperDialogFlowListener re-checks that queue too).
        preJoinDialogService.approvePreJoinForceLogin(name);
    }
}
