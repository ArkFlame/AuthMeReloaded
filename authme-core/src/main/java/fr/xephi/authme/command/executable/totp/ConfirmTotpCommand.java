package fr.xephi.authme.command.executable.totp;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.security.totp.GenerateTotpService;
import fr.xephi.authme.security.totp.TotpAuthenticator;
import fr.xephi.authme.security.totp.TotpAuthenticator.TotpGenerationResult;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.List;

/**
 * Command to enable TOTP by supplying the proper code as confirmation.
 */
public class ConfirmTotpCommand extends AbstractTotpPlayerCommand {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(ConfirmTotpCommand.class);

    @Inject
    private GenerateTotpService generateTotpService;

    @Inject
    private DataSource dataSource;

    @Inject
    private BukkitService bukkitService;

    @Inject
    private TotpAuthenticator totpAuthenticator;

    @Override
    protected void handlePlayer(Player player, PlayerAuth auth, List<String> arguments) {
        if (auth.getTotpKey() != null) {
            messages.send(player, MessageKey.TWO_FACTOR_ALREADY_ENABLED);
            return;
        }
        verifyTotpCodeConfirmation(player, auth, arguments.get(0));
    }

    private void verifyTotpCodeConfirmation(Player player, PlayerAuth auth, String inputTotpCode) {
        // Look the pending key up once; reusing it for validation avoids a second expiring-map read
        TotpGenerationResult totpDetails = generateTotpService.getGeneratedTotpKey(player);
        if (totpDetails == null) {
            messages.send(player, MessageKey.TWO_FACTOR_ENABLE_ERROR_NO_CODE);
            return;
        }
        if (!totpAuthenticator.isValidCode(totpDetails.getTotpKey(), inputTotpCode)) {
            // Cap guesses per pending key: once the limit is hit the key is dropped and the player must run /totp add
            boolean discarded = generateTotpService.recordFailedConfirmation(player);
            messages.send(player, discarded
                ? MessageKey.TWO_FACTOR_ENABLE_ERROR_NO_CODE
                : MessageKey.TWO_FACTOR_ENABLE_ERROR_WRONG_CODE);
            return;
        }
        // The key insert hits the database: keep it off the server thread
        bukkitService.runTaskOptionallyAsync(() -> insertTotpKeyIntoDatabase(player, auth, totpDetails));
    }

    private void insertTotpKeyIntoDatabase(Player player, PlayerAuth auth, TotpGenerationResult totpDetails) {
        String totpKey = totpDetails.getTotpKey();
        String playerName = player.getName();
        // Conditional write: a concurrent or stale confirmation must not replace a key that is already set.
        boolean updated = dataSource.enableTotpKey(playerName, totpKey);
        // Only discard the generated key once it has been persisted, so a failed DB write can be retried
        // without forcing the player to run /totp add (and rescan the QR code) again.
        if (updated) {
            generateTotpService.removeGenerateTotpKey(player);
            logger.info("Player '" + playerName + "' has successfully added a TOTP key to their account");
        }
        applyTotpKeyUpdate(player, auth, updated, totpKey, MessageKey.TWO_FACTOR_ENABLE_SUCCESS);
    }
}
