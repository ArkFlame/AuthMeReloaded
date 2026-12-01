package fr.xephi.authme.service.bungeecord;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import fr.xephi.authme.AuthMe;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.proxy.ProxyMessageType;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.Messenger;

import javax.inject.Inject;
import java.util.List;
import java.util.Locale;

public class BungeeSender implements SettingsDependent {

    private static final int PREMIUM_LIST_CHUNK_SIZE = 1000;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(BungeeSender.class);
    private final AuthMe plugin;
    private final BukkitService bukkitService;

    private volatile boolean isEnabled;
    private volatile String destinationServerOnLogin;

    @Inject
    BungeeSender(AuthMe plugin, BukkitService bukkitService, Settings settings) {
        this.plugin = plugin;
        this.bukkitService = bukkitService;
        reload(settings);
    }

    @Override
    public void reload(Settings settings) {
        this.isEnabled = settings.getProperty(HooksSettings.BUNGEECORD);
        this.destinationServerOnLogin = settings.getProperty(HooksSettings.BUNGEECORD_SERVER);
        Messenger messenger = plugin.getServer().getMessenger();
        if (messenger == null) {
            return;
        }
        setOutgoingChannel(messenger, ProxyMessageType.BUNGEE_CHANNEL, isEnabled);
        setOutgoingChannel(messenger, ProxyMessageType.CHANNEL, isEnabled);
    }

    /** Registers or unregisters an outgoing channel so that its state matches the given flag. */
    private void setOutgoingChannel(Messenger messenger, String channel, boolean register) {
        boolean registered = messenger.isOutgoingChannelRegistered(plugin, channel);
        if (register && !registered) {
            messenger.registerOutgoingPluginChannel(plugin, channel);
        } else if (!register && registered) {
            messenger.unregisterOutgoingPluginChannel(plugin, channel);
        }
    }

    public boolean isEnabled() {
        return isEnabled;
    }

    /**
     * Send a player to a specified server. If no server is configured, this will
     * do nothing.
     *
     * @param player The player to send.
     */
    public void connectPlayerOnLogin(Player player) {
        if (!isEnabled || destinationServerOnLogin.isEmpty()) {
            return;
        }
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("Connect");
        out.writeUTF(destinationServerOnLogin);
        byte[] payload = out.toByteArray();
        // Add a small delay, just in case...
        bukkitService.scheduleSyncDelayedTask(player, () ->
            bukkitService.sendBungeeMessage(player, payload), 20L);
    }

    /**
     * Sends a message to the AuthMe plugin messaging channel, if enabled.
     *
     * @param player the player related to the message
     * @param type the message type, see {@link ProxyMessageType}
     */
    public void sendAuthMeBungeecordMessage(Player player, ProxyMessageType type) {
        if (!isEnabled) {
            return;
        }
        if (!plugin.isEnabled()) {
            logger.debug("Tried to send a " + type + " bungeecord message but the plugin was disabled!");
            return;
        }
        bukkitService.sendAuthMePluginMessage(player, buildMessage(type, player.getName()));
    }

    /**
     * Notifies the proxy that the given username has been enrolled as premium.
     * Uses any online player as the message carrier.
     *
     * @param username the player name (will be lowercased)
     */
    public void sendPremiumSet(String username) {
        sendPremiumNotification(ProxyMessageType.PREMIUM_SET, username);
    }

    /**
     * Notifies the proxy that a pending premium verification has been started for the given
     * username. The proxy should force Mojang authentication on the next connection but must
     * NOT auto-login the player via {@code PERFORM_LOGIN}, which is reserved for confirmed
     * premium players.
     *
     * @param username the player name (will be lowercased)
     */
    public void sendPremiumPendingSet(String username) {
        sendPremiumNotification(ProxyMessageType.PREMIUM_PENDING_SET, username);
    }

    /**
     * Notifies the proxy that premium mode has been disabled for the given username.
     *
     * @param username the player name (will be lowercased)
     */
    public void sendPremiumUnset(String username) {
        sendPremiumNotification(ProxyMessageType.PREMIUM_UNSET, username);
    }

    /**
     * Sends the full list of premium usernames to the proxy using the given carrier player.
     * The list is split into chunks of at most 1 000 names to stay within the plugin-messaging
     * 32 767-byte limit per message; an empty list produces a single empty last chunk.
     *
     * @param carrier          the player used as message carrier
     * @param premiumUsernames the list of premium usernames (lowercase)
     */
    public void sendPremiumList(Player carrier, List<String> premiumUsernames) {
        if (!isEnabled || !plugin.isEnabled()) {
            return;
        }
        int total = premiumUsernames.size();
        int numChunks = Math.max(1, (total + PREMIUM_LIST_CHUNK_SIZE - 1) / PREMIUM_LIST_CHUNK_SIZE);
        for (int i = 0; i < numChunks; i++) {
            int fromIndex = i * PREMIUM_LIST_CHUNK_SIZE;
            int toIndex = Math.min(fromIndex + PREMIUM_LIST_CHUNK_SIZE, total);
            // One pass per chunk: no subList view, stream pipeline or joining collector.
            StringBuilder csv = new StringBuilder((toIndex - fromIndex) * 16);
            for (int j = fromIndex; j < toIndex; j++) {
                if (j > fromIndex) {
                    csv.append(',');
                }
                csv.append(premiumUsernames.get(j).toLowerCase(Locale.ROOT));
            }
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF(ProxyMessageType.PREMIUM_LIST_CHUNK.getId());
            out.writeUTF(i + ":" + (i == numChunks - 1 ? "1" : "0") + ":" + csv);
            bukkitService.sendAuthMePluginMessage(carrier, out.toByteArray());
        }
    }

    private static byte[] buildMessage(ProxyMessageType type, String name) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF(type.getId());
        out.writeUTF(name.toLowerCase(Locale.ROOT));
        return out.toByteArray();
    }

    private void sendPremiumNotification(ProxyMessageType type, String username) {
        if (!isEnabled || !plugin.isEnabled()) {
            return;
        }
        Player carrier = bukkitService.getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier == null) {
            logger.warning("Cannot send premium notification to proxy: no online player available as carrier."
                + " Premium state may be stale on the proxy until the next full resync.");
            return;
        }
        byte[] payload = buildMessage(type, username);
        bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(() ->
            bukkitService.sendAuthMePluginMessage(carrier, payload));
    }

}
