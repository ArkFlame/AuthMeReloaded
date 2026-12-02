package fr.xephi.authme.process.register.executors;

import fr.xephi.authme.data.auth.PlayerAuth;
import org.bukkit.entity.Player;

/**
 * Parent of all registration parameters.
 */
public abstract class RegistrationParameters {

    private final Player player;
    /** Single snapshot of the player's name, reused by every step of the registration. */
    private final String playerName;
    /** The account this registration persisted, set by the registration service once saved; may be null. */
    private PlayerAuth persistedAuth;

    /** Constructor. */
    public RegistrationParameters(Player player) {
        this.player = player;
        this.playerName = player.getName();
    }

    public Player getPlayer() {
        return player;
    }

    public PlayerAuth getPersistedAuth() {
        return persistedAuth;
    }

    public void setPersistedAuth(PlayerAuth persistedAuth) {
        this.persistedAuth = persistedAuth;
    }

    public String getPlayerName() {
        return playerName;
    }
}
