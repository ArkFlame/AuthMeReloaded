package fr.xephi.authme.listener;

import com.destroystokyo.paper.profile.PlayerProfile;
import fr.xephi.authme.events.PreJoinDialogEvent;
import fr.xephi.authme.service.BukkitService;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import org.bukkit.Bukkit;
import org.bukkit.plugin.PluginManager;

import java.net.InetSocketAddress;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Fires the cancellable {@link PreJoinDialogEvent} on the configuration-phase thread (always asynchronous).
 */
final class PreJoinDialogEventBridge {

    private static final Logger LOGGER = Logger.getLogger(PreJoinDialogEventBridge.class.getName());

    private PreJoinDialogEventBridge() {
    }

    /**
     * Cancelling the event suppresses only this dialog; a listener exception is logged and must not stop the join.
     *
     * @return {@code true} if AuthMe should show the dialog, {@code false} if a listener cancelled it
     */
    static boolean shouldShowDialog(PreJoinDialogEvent.DialogType dialogType, String playerName,
                                    PlayerConfigurationConnection connection, BukkitService bukkitService) {
        InetSocketAddress clientAddress = connection.getClientAddress();
        PlayerProfile profile = connection.getProfile();
        PreJoinDialogEvent event = new PreJoinDialogEvent(playerName, profile == null ? null : profile.getId(),
            clientAddress == null ? null : clientAddress.getAddress(), dialogType,
            dialogType == PreJoinDialogEvent.DialogType.LOGIN, true);
        try {
            if (bukkitService != null) {
                bukkitService.callEvent(event);
            } else {
                PluginManager pluginManager = Bukkit.getPluginManager();
                if (pluginManager != null) {
                    pluginManager.callEvent(event);
                }
            }
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "A PreJoinDialogEvent listener threw an exception", e);
        }
        return !event.isCancelled();
    }
}
