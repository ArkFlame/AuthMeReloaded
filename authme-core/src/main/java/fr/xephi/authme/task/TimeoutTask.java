package fr.xephi.authme.task;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import org.bukkit.entity.Player;

/**
 * Kicks a player if he hasn't logged in (scheduled to run after a configured delay).
 */
public class TimeoutTask implements Runnable {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(TimeoutTask.class);

    private final Player player;
    private final String message;
    private final PlayerCache playerCache;

    public TimeoutTask(Player player, String message, PlayerCache playerCache) {
        this.message = message;
        this.player = player;
        this.playerCache = playerCache;
    }

    @Override
    public void run() {
        try {
            if (!playerCache.isAuthenticated(player.getName())) {
                player.kickPlayer(message);
            }
        } catch (RuntimeException e) {
            logger.logException("Could not kick '" + player.getName() + "' for login timeout:", e);
        }
    }
}
