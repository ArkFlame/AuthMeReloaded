package fr.xephi.authme.security.totp;

import fr.xephi.authme.initialization.HasCleanup;
import fr.xephi.authme.security.totp.TotpAuthenticator.TotpGenerationResult;
import fr.xephi.authme.util.expiring.ExpiringMap;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.concurrent.TimeUnit;

/**
 * Handles the generation of new TOTP secrets for players.
 */
public class GenerateTotpService implements HasCleanup {

    /** Maximum number of wrong confirmation codes accepted for one pending key before it is discarded. */
    static final int MAX_FAILED_CONFIRMATIONS = 5;

    private final ExpiringMap<String, TotpGenerationResult> totpKeys;
    private final ExpiringMap<String, Integer> failedConfirmations;

    @Inject
    private TotpAuthenticator totpAuthenticator;

    GenerateTotpService() {
        this.totpKeys = new ExpiringMap<>(5, TimeUnit.MINUTES);
        this.failedConfirmations = new ExpiringMap<>(5, TimeUnit.MINUTES);
    }

    /**
     * Generates a new TOTP key and returns the corresponding QR code.
     *
     * @param player the player to save the TOTP key for
     * @return TOTP generation result
     */
    public TotpGenerationResult generateTotpKey(Player player) {
        TotpGenerationResult credentials = totpAuthenticator.generateTotpKey(player);
        String name = normalizeName(player);
        totpKeys.put(name, credentials);
        failedConfirmations.remove(name);
        return credentials;
    }

    /**
     * Records a wrong confirmation code for the player's pending key. A 6-digit code can otherwise be
     * guessed without limit, so the pending key is discarded once {@link #MAX_FAILED_CONFIRMATIONS} is reached.
     *
     * @param player the player who entered a wrong code
     * @return true if the pending key was discarded because the attempt limit was reached
     */
    public synchronized boolean recordFailedConfirmation(Player player) {
        String name = normalizeName(player);
        Integer previous = failedConfirmations.get(name);
        int failures = (previous == null ? 0 : previous) + 1;
        if (failures >= MAX_FAILED_CONFIRMATIONS) {
            removeGenerateTotpKey(player);
            return true;
        }
        failedConfirmations.put(name, failures);
        return false;
    }

    /**
     * Returns the generated TOTP secret of a player, if available and not yet expired.
     *
     * @param player the player to retrieve the TOTP key for
     * @return TOTP generation result
     */
    public TotpGenerationResult getGeneratedTotpKey(Player player) {
        return totpKeys.get(normalizeName(player));
    }

    public void removeGenerateTotpKey(Player player) {
        String name = normalizeName(player);
        totpKeys.remove(name);
        failedConfirmations.remove(name);
    }

    /**
     * Returns whether the given totp code is correct for the generated TOTP key of the player.
     *
     * @param player the player to verify the code for
     * @param totpCode the totp code to verify with the generated secret
     * @return true if the input code is correct, false if the code is invalid or no unexpired totp key is available
     */
    public boolean isTotpCodeCorrectForGeneratedTotpKey(Player player, String totpCode) {
        TotpGenerationResult totpDetails = getGeneratedTotpKey(player);
        return totpDetails != null && totpAuthenticator.isValidCode(totpDetails.getTotpKey(), totpCode);
    }

    @Override
    public void performCleanup() {
        totpKeys.removeExpiredEntries();
        failedConfirmations.removeExpiredEntries();
    }

    private static String normalizeName(Player player) {
        return TotpAuthenticator.normalizePlayerName(player.getName());
    }
}
