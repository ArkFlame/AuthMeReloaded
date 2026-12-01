package fr.xephi.authme.service;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.initialization.HasCleanup;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.mail.EmailService;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.PlayerUtils;
import fr.xephi.authme.util.RandomStringUtils;
import fr.xephi.authme.util.expiring.Duration;
import fr.xephi.authme.util.expiring.ExpiringMap;
import fr.xephi.authme.util.expiring.ExpiringSet;
import org.bukkit.entity.Player;

import javax.annotation.PostConstruct;
import javax.inject.Inject;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static fr.xephi.authme.settings.properties.EmailSettings.RECOVERY_PASSWORD_LENGTH;

/**
 * Manager for password recovery.
 */
public class PasswordRecoveryService implements Reloadable, HasCleanup {
    
    private final ConsoleLogger logger = ConsoleLoggerFactory.get(PasswordRecoveryService.class);

    @Inject
    private CommonService commonService;

    @Inject
    private DataSource dataSource;

    @Inject
    private EmailService emailService;

    @Inject
    private PasswordSecurity passwordSecurity;

    @Inject
    private RecoveryCodeService recoveryCodeService;

    @Inject
    private PlayerCache playerCache;

    @Inject
    private SessionService sessionService;

    @Inject
    private Messages messages;

    private volatile ExpiringSet<String> emailCooldown;
    private volatile ExpiringMap<String, String> successfulRecovers;

    @PostConstruct
    private void initEmailCooldownSet() {
        emailCooldown = new ExpiringSet<>(0, TimeUnit.SECONDS);
        successfulRecovers = new ExpiringMap<>(0, TimeUnit.MINUTES);
        reload();
    }

    /**
     * Create a new recovery code and send it to the player
     * via email.
     *
     * @param player The player getting the code.
     * @param email The email to send the code to.
     */
    public void createAndSendRecoveryCode(Player player, String email) {
        if (!checkEmailCooldown(player)) {
            return;
        }

        String name = player.getName();
        String recoveryCode = recoveryCodeService.generateCode(name);
        boolean couldSendMail = emailService.sendRecoveryCode(name, email, recoveryCode);
        if (couldSendMail) {
            commonService.send(player, MessageKey.RECOVERY_CODE_SENT);
            emailCooldown.add(name.toLowerCase(Locale.ROOT));
        } else {
            // Never keep a code that was not delivered: it remains a valid second factor until it expires.
            recoveryCodeService.removeCode(name);
            commonService.send(player, MessageKey.EMAIL_SEND_FAILURE);
        }
    }

    /**
     * Generate a new password and send it to the player via
     * email. The database is only updated with the new password
     * once the email has been sent, so the old password keeps
     * working if sending fails.
     *
     * @param player The player recovering their password.
     * @param email The email to send the password to.
     */
    public void generateAndSendNewPassword(Player player, String email) {
        if (!checkEmailCooldown(player)) {
            return;
        }

        String name = player.getName();
        String thePass = RandomStringUtils.generate(commonService.getProperty(RECOVERY_PASSWORD_LENGTH));
        HashedPassword hashNew = passwordSecurity.computeHash(thePass, name);

        logger.info("Generating new password for '" + name + "'");

        boolean couldSendMail = emailService.sendPasswordMail(name, email, thePass);
        if (!couldSendMail) {
            commonService.send(player, MessageKey.EMAIL_SEND_FAILURE);
            return;
        }
        if (!dataSource.updatePassword(name, hashNew)) {
            logger.warning("Could not save the new password of '" + name + "' after sending it by email");
            commonService.send(player, MessageKey.ERROR);
            return;
        }
        applyPasswordChange(name, hashNew);
        commonService.send(player, MessageKey.RECOVERY_EMAIL_SENT_MESSAGE);
        emailCooldown.add(name.toLowerCase(Locale.ROOT));
    }

    /**
     * Revokes the stored session and refreshes the cached auth after a password change was persisted.
     * Call this only after the database write succeeded, so a failed update keeps the old session and
     * cache intact. Re-reading the cache entry avoids mutating a stale instance a concurrent action
     * may have replaced, and the methods used here are idempotent.
     *
     * @param name the player's name
     * @param newHash the password hash that was persisted
     */
    public void applyPasswordChange(String name, HashedPassword newHash) {
        String key = name.toLowerCase(Locale.ROOT);
        PlayerAuth cachedAuth = playerCache.getAuth(key);
        if (cachedAuth != null) {
            PlayerAuth updatedAuth = cachedAuth.copy();
            updatedAuth.setPassword(newHash);
            playerCache.updatePlayerIfPresent(updatedAuth);
        }
        sessionService.revokeSession(key);
    }

    /**
     * Allows a player to change their password after
     * correctly entering a recovery code.
     *
     * @param player The player recovering their password.
     */
    public void addSuccessfulRecovery(Player player) {
        String name = player.getName();
        String address = PlayerUtils.getPlayerIp(player);

        successfulRecovers.put(name.toLowerCase(Locale.ROOT), address);
        commonService.send(player, MessageKey.RECOVERY_CHANGE_PASSWORD);
    }

    /**
     * Removes a player from the list of successful recovers so that he can
     * no longer use the /email setpassword command.
     *
     * @param player The player to remove.
     */
    public void removeFromSuccessfulRecovery(Player player) {
        successfulRecovers.remove(player.getName().toLowerCase(Locale.ROOT));
    }

    /**
     * Check if a player is able to have emails sent.
     *
     * @param player The player to check.
     * @return True if the player is not on cooldown.
     */
    public boolean isOnEmailCooldown(Player player) {
        return emailCooldown.getExpiration(player.getName().toLowerCase(Locale.ROOT)).getDuration() > 0;
    }

    private boolean checkEmailCooldown(Player player) {
        Duration waitDuration = emailCooldown.getExpiration(player.getName().toLowerCase(Locale.ROOT));
        if (waitDuration.getDuration() > 0) {
            String durationText = messages.formatDuration(waitDuration);
            messages.send(player, MessageKey.EMAIL_COOLDOWN_ERROR, durationText);
            return false;
        }
        return true;
    }

    /**
     * Checks if a player can change their password after recovery
     * using the /email setpassword command.
     *
     * @param player The player to check.
     * @return True if the player can change their password.
     */
    public boolean canChangePassword(Player player) {
        String name = player.getName().toLowerCase(Locale.ROOT);
        String playerAddress = PlayerUtils.getPlayerIp(player);
        String storedAddress = successfulRecovers.get(name);

        return storedAddress != null && playerAddress.equals(storedAddress);
    }

    @Override
    public void reload() {
        emailCooldown.setExpiration(
            commonService.getProperty(SecuritySettings.EMAIL_RECOVERY_COOLDOWN_SECONDS), TimeUnit.SECONDS);
        successfulRecovers.setExpiration(
            commonService.getProperty(SecuritySettings.PASSWORD_CHANGE_TIMEOUT), TimeUnit.MINUTES);
    }

    @Override
    public void performCleanup() {
        emailCooldown.removeExpiredEntries();
        successfulRecovers.removeExpiredEntries();
    }
}
