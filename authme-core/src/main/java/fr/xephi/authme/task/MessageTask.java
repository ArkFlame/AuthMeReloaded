package fr.xephi.authme.task;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import org.bukkit.entity.Player;

/**
 * Message shown to a player in a regular interval as long as he is not logged in.
 * Scheduling is owned by {@link fr.xephi.authme.service.BukkitService}; this task is a
 * plain {@link Runnable} and holds no Bukkit scheduler state itself.
 */
public class MessageTask implements Runnable {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(MessageTask.class);

    private final Player player;
    private final String[] message;
    private volatile boolean isMuted;

    /**
     * Constructor.
     *
     * @param player the player to show the message to
     * @param lines the message lines
     */
    public MessageTask(Player player, String[] lines) {
        this.player = player;
        this.message = lines;
    }

    public void setMuted(boolean isMuted) {
        this.isMuted = isMuted;
    }

    @Override
    public void run() {
        // A repeating reminder may still be pending after the player has left or the plugin was
        // disabled; never send to an offline player.
        if (!isMuted && player.isOnline()) {
            try {
                player.sendMessage(message);
            } catch (RuntimeException e) {
                // An exception escaping a repeating task makes Bukkit cancel it for good.
                logger.logException("Could not send a reminder to '" + player.getName() + "':", e);
            }
        }
    }
}
