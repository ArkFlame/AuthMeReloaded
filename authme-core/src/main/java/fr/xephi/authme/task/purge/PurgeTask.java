package fr.xephi.authme.task.purge;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.permission.PlayerStatePermission;
import fr.xephi.authme.service.CancellableTask;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

class PurgeTask implements Runnable {

    //how many players we should check for each tick
    private static final int INTERVAL_CHECK = 5;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(PurgeTask.class);
    private final PurgeService purgeService;
    private final PermissionsManager permissionsManager;
    private final UUID sender;
    private final Set<String> toPurge;

    private final OfflinePlayer[] offlinePlayers;
    private final int totalPurgeCount;

    private final Set<OfflinePlayer> playerPortion = new HashSet<>(INTERVAL_CHECK);
    private final Set<String> namePortion = new HashSet<>(INTERVAL_CHECK);
    private int nextPlayerIndex;
    private boolean nameLookupStarted;
    private CancellableTask taskHandle;
    private boolean cancellationRequested;

    /**
     * Constructor.
     *
     * @param service the purge service
     * @param permissionsManager the permissions manager
     * @param sender the sender who initiated the purge, or null
     * @param toPurge lowercase names to purge
     * @param offlinePlayers offline players to map to the names
     */
    PurgeTask(PurgeService service, PermissionsManager permissionsManager, CommandSender sender,
              Set<String> toPurge, OfflinePlayer[] offlinePlayers) {
        this.purgeService = service;
        this.permissionsManager = permissionsManager;

        this.sender = sender instanceof Player ? ((Player) sender).getUniqueId() : null;

        this.toPurge = toPurge;
        this.totalPurgeCount = toPurge.size();
        this.offlinePlayers = offlinePlayers;
    }

    @Override
    public void run() {
        try {
            if (isPluginDisabled()) {
                logger.info("Purge aborted: AuthMe is disabled");
                cancelTask();
                purgeService.setPurging(false);
                return;
            }
            if (toPurge.isEmpty()) { // everything was removed
                finish();
                return;
            }

            playerPortion.clear();
            namePortion.clear();
            if (nextPlayerIndex >= offlinePlayers.length) {
                purgeRemainingNames();
            } else {
                purgeOfflinePlayerPortion();
            }

            purgeService.executePurge(playerPortion, namePortion);
            if ((nextPlayerIndex / INTERVAL_CHECK) % 20 == 0) {
                sendMessage("[AuthMe] Purge progress " + (totalPurgeCount - toPurge.size()) + '/' + totalPurgeCount);
            }
        } catch (RuntimeException e) {
            // An exception escaping a repeating task makes Bukkit cancel it. Since finish() is
            // then never called, isPurging would stay true and reject every future purge request.
            logger.logException("Unexpected error while purging; cancelling the purge task", e);
            cancelTask();
            purgeService.setPurging(false);
        }
    }

    private void purgeOfflinePlayerPortion() {
        for (int i = 0; i < INTERVAL_CHECK && nextPlayerIndex + i < offlinePlayers.length; i++) {
            OfflinePlayer offlinePlayer = offlinePlayers[nextPlayerIndex + i];
            String name = offlinePlayer.getName();
            if (name != null && toPurge.remove(name.toLowerCase(Locale.ROOT))) {
                if (!permissionsManager.loadUserData(offlinePlayer)) {
                    logger.warning("Unable to check if the user " + name + " can be purged!");
                } else if (!permissionsManager.hasPermissionOffline(
                        offlinePlayer, PlayerStatePermission.BYPASS_PURGE)) {
                    playerPortion.add(offlinePlayer);
                    namePortion.add(name);
                }
            }
        }
        nextPlayerIndex += INTERVAL_CHECK;
    }

    /** Purges names with no matching OfflinePlayer, at most one portion per tick. */
    private void purgeRemainingNames() {
        if (!nameLookupStarted) {
            logger.info("Finished lookup of offlinePlayers. Begin looking purging player names only");
            nameLookupStarted = true;
        }
        Iterator<String> names = toPurge.iterator();
        for (int i = 0; i < INTERVAL_CHECK && names.hasNext(); i++) {
            String name = names.next();
            names.remove();
            if (!permissionsManager.hasPermissionOffline(name, PlayerStatePermission.BYPASS_PURGE)) {
                namePortion.add(name);
            }
        }
    }

    private boolean isPluginDisabled() {
        Server server = Bukkit.getServer();
        if (server == null) {
            return false;
        }
        PluginManager pluginManager = server.getPluginManager();
        if (pluginManager == null) {
            return false;
        }
        Plugin plugin = pluginManager.getPlugin("AuthMe");
        return plugin != null && !plugin.isEnabled();
    }

    private void finish() {
        cancelTask();

        // Show a status message
        sendMessage(ChatColor.GREEN + "[AuthMe] Database has been purged successfully");

        logger.info("Purge finished!");
        purgeService.setPurging(false);
    }

    void setTaskHandle(CancellableTask taskHandle) {
        synchronized (this) {
            if (!cancellationRequested) {
                this.taskHandle = taskHandle;
                return;
            }
        }
        taskHandle.cancel();
    }

    private void sendMessage(String message) {
        Player player = sender == null ? null : Bukkit.getPlayer(sender);
        if (player != null) {
            player.sendMessage(message);
        } else if (sender == null) {
            Bukkit.getConsoleSender().sendMessage(message);
        }
    }

    private void cancelTask() {
        CancellableTask handle;
        synchronized (this) {
            handle = taskHandle;
            if (handle == null) {
                cancellationRequested = true;
                return;
            }
        }
        handle.cancel();
    }
}
