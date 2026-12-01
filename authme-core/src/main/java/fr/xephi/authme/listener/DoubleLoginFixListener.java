package fr.xephi.authme.listener;

import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.settings.properties.SecuritySettings;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import javax.inject.Inject;
import java.util.Collection;

/**
 * Prevents "ghost players" by kicking a player whose name is already online.
 * The behavior is opt-in via {@link SecuritySettings#ANTI_GHOST_PLAYERS}.
 */
public class DoubleLoginFixListener implements Listener {

    @Inject
    private CommonService commonService;

    @Inject
    private BukkitService bukkitService;

    @EventHandler
    public void onDuplicateNameJoin(PlayerJoinEvent event) {
        if (!commonService.getProperty(SecuritySettings.ANTI_GHOST_PLAYERS)) {
            return;
        }

        Server server = Bukkit.getServer();
        if (server == null) {
            return;
        }
        Collection<? extends Player> onlinePlayers = server.getOnlinePlayers();
        // A single online player cannot be a duplicate: skip the set and the per-name lowercasing.
        if (onlinePlayers == null || onlinePlayers.size() < 2) {
            return;
        }
        Player joiner = event.getPlayer();
        String joinerName = joiner == null ? null : joiner.getName();
        if (joinerName == null || joinerName.isEmpty()) {
            return;
        }
        for (Player player : onlinePlayers) {
            // The joining player is the one to kick: never kick an established session that happens
            // to come later in the unordered online-player set.
            if (player == joiner || player.equals(joiner)) {
                continue;
            }
            String name = player.getName();
            if (name != null && name.equalsIgnoreCase(joinerName)) {
                // The duplicate belongs to another thread on Folia: kick it on its own scheduler.
                final String kickMessage = commonService.retrieveSingleMessage(joiner, MessageKey.DOUBLE_LOGIN_FIX);
                bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(joiner, () -> joiner.kickPlayer(kickMessage));
                return;
            }
        }
    }
}
