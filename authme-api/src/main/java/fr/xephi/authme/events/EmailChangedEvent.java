package fr.xephi.authme.events;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

import java.util.Objects;

/**
 * This event is called when a player adds or changes his email address.
 */
public class EmailChangedEvent extends AbstractCancellableEvent {
    private static final HandlerList handlers = new HandlerList();
    private final Player player;
    private final String oldEmail;
    private final String newEmail;

    /**
     * @param player The player that changed the email
     * @param oldEmail The old email the player had on file, or {@code null} when the player adds an email
     * @param newEmail The new email the player tries to set
     * @param isAsync whether this event should be called asynchronously
     */
    public EmailChangedEvent(Player player, String oldEmail, String newEmail, boolean isAsync) {
        super(isAsync);
        this.player = player;
        this.oldEmail = oldEmail;
        this.newEmail = Objects.requireNonNull(newEmail, "newEmail");
    }

    /**
     * Returns the player who changed the email.
     *
     * @return The player who changed the email, never {@code null}
     */
    public Player getPlayer() {
        return player;
    }

    /**
     * Gets the old email in case the user tries to change an existing email.
     *
     * @return The old email stored on file, or {@code null} when the user never had an email and adds a new one
     */
    public String getOldEmail() {
        return oldEmail;
    }

    /**
     * Gets the new email.
     *
     * @return The email the user is trying to set, never {@code null}; when the user adds an email and
     *         never had one before, this is where that email can be found
     */
    public String getNewEmail() {
        return newEmail;
    }

    @Override
    public HandlerList getHandlers() {
        return handlers;
    }

    /** Returns this event's handler list; never {@code null}. */
    public static HandlerList getHandlerList() {
        return handlers;
    }
}
