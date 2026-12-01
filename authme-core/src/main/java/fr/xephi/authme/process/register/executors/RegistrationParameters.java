package fr.xephi.authme.process.register.executors;

import org.bukkit.entity.Player;

/**
 * Parent of all registration parameters.
 */
public abstract class RegistrationParameters {

    private final Player player;
    /** Single snapshot of the player's name, reused by every step of the registration. */
    private final String playerName;

    /** Constructor. */
    public RegistrationParameters(Player player) {
        this.player = player;
        this.playerName = player.getName();
    }

    public Player getPlayer() {
        return player;
    }

    public String getPlayerName() {
        return playerName;
    }
}
