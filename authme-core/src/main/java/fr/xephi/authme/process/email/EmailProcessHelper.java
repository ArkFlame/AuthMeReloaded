package fr.xephi.authme.process.email;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.mail.EmailService;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.PendingEmailVerificationCache;
import fr.xephi.authme.util.RandomStringUtils;
import org.bukkit.entity.Player;

/** Steps shared by the email-related asynchronous processes. */
final class EmailProcessHelper {

    private EmailProcessHelper() {
    }

    /** Sends a confirmation code to the new address and holds it pending until confirmed. */
    static void sendConfirmationCode(CommonService service, EmailService emailService,
                                     PendingEmailVerificationCache pendingCache, ConsoleLogger logger,
                                     Player player, String email) {
        String playerName = player.getName();
        String code = RandomStringUtils.generateNum(6);
        boolean sent;
        try {
            sent = emailService.sendEmailConfirmationMail(playerName, email, code);
        } catch (RuntimeException e) {
            logger.logException("Could not send confirmation email for player '" + playerName + "':", e);
            sent = false;
        }
        if (sent) {
            pendingCache.addPending(playerName, email, code);
            service.send(player, MessageKey.EMAIL_CONFIRM_CODE_SENT, email);
        } else {
            // No pending entry was stored, so the player can request another code without being locked out.
            service.send(player, MessageKey.EMAIL_SEND_FAILURE);
        }
    }

    /**
     * Persists the new address and informs the player; returns true if it was saved successfully.
     * Any failure restores the auth object so the shared cache never holds an unpersisted address.
     */
    static boolean persistEmail(CommonService service, DataSource dataSource, PlayerCache playerCache,
                                ConsoleLogger logger, PlayerAuth auth, Player player, String email,
                                MessageKey successKey) {
        String previousEmail = auth.getEmail();
        auth.setEmail(email);
        boolean saved;
        try {
            saved = dataSource.updateEmail(auth);
        } catch (RuntimeException e) {
            logger.logException("Could not save email for player '" + player.getName() + "':", e);
            auth.setEmail(previousEmail);
            service.send(player, MessageKey.ERROR);
            return false;
        }
        if (!saved) {
            // auth usually is the instance held by the player cache, so undo the change that was not persisted.
            auth.setEmail(previousEmail);
            service.send(player, MessageKey.ERROR);
            return false;
        }
        playerCache.updatePlayerIfPresent(auth);
        service.send(player, successKey);
        return true;
    }

    /** Tells a player who is not logged in to log in or to register, based on his account status. */
    static void sendUnloggedMessage(CommonService service, DataSource dataSource, Player player) {
        service.send(player, dataSource.isAuthAvailable(player.getName())
            ? MessageKey.LOGIN_MESSAGE
            : MessageKey.REGISTER_MESSAGE);
    }
}
