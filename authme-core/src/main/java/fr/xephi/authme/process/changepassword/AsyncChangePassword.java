package fr.xephi.authme.process.changepassword;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.process.AsynchronousProcess;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.SessionService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.Locale;

public class AsyncChangePassword implements AsynchronousProcess {
    
    private final ConsoleLogger logger = ConsoleLoggerFactory.get(AsyncChangePassword.class);

    @Inject
    private DataSource dataSource;

    @Inject
    private CommonService commonService;

    @Inject
    private PasswordSecurity passwordSecurity;

    @Inject
    private PlayerCache playerCache;

    @Inject
    private SessionService sessionService;

    /**
     * Change password for an online player
     *
     * @param player the player
     * @param oldPassword the old password used by the player
     * @param newPassword the new password chosen by the player
     */
    public void changePassword(Player player, String oldPassword, String newPassword) {
        String playerName = player.getName();
        String name = playerName.toLowerCase(Locale.ROOT);
        PlayerAuth auth = playerCache.getAuth(name);
        if (auth == null) {
            return;
        }
        if (passwordSecurity.comparePassword(oldPassword, auth.getPassword(), playerName)) {
            HashedPassword hashedPassword = passwordSecurity.computeHash(newPassword, name);

            if (!dataSource.updatePassword(name, hashedPassword)) {
                commonService.send(player, MessageKey.ERROR);
                return;
            }

            updateCachedPassword(name, hashedPassword);
            commonService.send(player, MessageKey.PASSWORD_CHANGED_SUCCESS);
            // Best-effort: the password is already persisted, so a revoke failure must not hide the success.
            try {
                sessionService.revokeSession(name);
            } catch (RuntimeException e) {
                logger.logException("Could not revoke session of '" + name + "' after password change:", e);
            }
            logger.info(playerName + " changed his password");
        } else {
            commonService.send(player, MessageKey.WRONG_PASSWORD);
        }
    }

    /**
     * Change a user's password as an administrator, without asking for the previous one
     *
     * @param sender who is performing the operation, null if called by other plugins
     * @param playerName the player name
     * @param newPassword the new password chosen for the player
     */
    public void changePasswordAsAdmin(CommandSender sender, String playerName, String newPassword) {
        String lowerCaseName = playerName.toLowerCase(Locale.ROOT);
        // Only used to determine whether the user exists; never reused for the cache update below.
        PlayerAuth cachedAuth = playerCache.getAuth(lowerCaseName);
        if (cachedAuth == null && !dataSource.isAuthAvailable(lowerCaseName)) {
            if (sender == null) {
                logger.warning("Tried to change password for user " + lowerCaseName + " but it doesn't exist!");
            } else {
                commonService.send(sender, MessageKey.UNKNOWN_USER);
            }
            return;
        }

        HashedPassword hashedPassword = passwordSecurity.computeHash(newPassword, lowerCaseName);
        if (dataSource.updatePassword(lowerCaseName, hashedPassword)) {
            updateCachedPassword(lowerCaseName, hashedPassword);
            sessionService.revokeSession(lowerCaseName);
            if (sender != null) {
                commonService.send(sender, MessageKey.PASSWORD_CHANGED_SUCCESS);
                logger.info(sender.getName() + " changed password of " + lowerCaseName);
            } else {
                logger.info("Changed password of " + lowerCaseName);
            }
        } else {
            if (sender != null) {
                commonService.send(sender, MessageKey.ERROR);
            }
            logger.warning("An error occurred while changing password for user " + lowerCaseName + "!");
        }
    }

    /**
     * Applies the new hash to the auth object that is in the cache at the time of the successful write.
     * Re-reading avoids mutating a stale capture that a concurrent quit/join may have replaced, and
     * {@link PlayerCache#updatePlayerIfPresent(PlayerAuth)} leaves the cache untouched if the player left.
     *
     * @param name the player's lowercase name
     * @param hashedPassword the password hash that was persisted
     */
    private void updateCachedPassword(String name, HashedPassword hashedPassword) {
        PlayerAuth currentAuth = playerCache.getAuth(name);
        if (currentAuth != null) {
            PlayerAuth updatedAuth = currentAuth.copy();
            updatedAuth.setPassword(hashedPassword);
            playerCache.updatePlayerIfPresent(updatedAuth);
        }
    }
}
