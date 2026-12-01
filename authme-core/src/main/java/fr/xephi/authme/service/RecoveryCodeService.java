package fr.xephi.authme.service;

import fr.xephi.authme.initialization.HasCleanup;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.RandomStringUtils;
import fr.xephi.authme.util.expiring.ExpiringMap;

import javax.inject.Inject;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manager for recovery codes.
 */
public class RecoveryCodeService implements SettingsDependent, HasCleanup {

    private final ExpiringMap<String, RecoveryEntry> recoveryCodes;
    private volatile int recoveryCodeLength;
    private volatile int recoveryCodeExpiration;
    private volatile int recoveryCodeMaxTries;

    @Inject
    RecoveryCodeService(Settings settings) {
        loadSettings(settings);
        recoveryCodes = new ExpiringMap<>(recoveryCodeExpiration, TimeUnit.HOURS);
    }

    /**
     * @return whether recovery codes are enabled or not
     */
    public boolean isRecoveryCodeNeeded() {
        return recoveryCodeLength > 0 && recoveryCodeExpiration > 0;
    }

    /**
     * Generates the recovery code for the given player.
     *
     * @param player the player to generate a code for
     * @return the generated code
     */
    public String generateCode(String player) {
        String code = RandomStringUtils.generateHex(recoveryCodeLength);

        recoveryCodes.put(player, new RecoveryEntry(code, recoveryCodeMaxTries));
        return code;
    }

    /**
     * Checks whether the supplied code is valid for the given player.
     *
     * @param player the player to check for
     * @param code the code to check
     * @return true if the code matches and has not expired, false otherwise
     */
    public boolean isCodeValid(String player, String code) {
        RecoveryEntry entry = recoveryCodes.get(player);
        if (entry == null) {
            // No code to check: an attempt against an absent code must not consume a try.
            return false;
        }
        entry.decrementTries();
        return entry.getCode().equals(code);
    }

    /**
     * Checks if a player has tries remaining to enter a code.
     *
     * @param player The player to check for.
     * @return True if the player has tries left.
     */
    public boolean hasTriesLeft(String player) {
        return getTriesLeft(player) > 0;
    }

    /**
     * Get the number of attempts a player has to enter a code.
     *
     * @param player The player to check for.
     * @return The number of tries left.
     */
    public int getTriesLeft(String player) {
        RecoveryEntry entry = recoveryCodes.get(player);
        return entry == null ? 0 : entry.getTries();
    }

    /**
     * Removes the player's recovery code if present.
     *
     * @param player the player
     */
    public void removeCode(String player) {
        recoveryCodes.remove(player);
    }

    @Override
    public void reload(Settings settings) {
        loadSettings(settings);
        recoveryCodes.setExpiration(recoveryCodeExpiration, TimeUnit.HOURS);
    }

    private void loadSettings(Settings settings) {
        recoveryCodeLength = settings.getProperty(SecuritySettings.RECOVERY_CODE_LENGTH);
        recoveryCodeExpiration = settings.getProperty(SecuritySettings.RECOVERY_CODE_HOURS_VALID);
        recoveryCodeMaxTries = settings.getProperty(SecuritySettings.RECOVERY_CODE_MAX_TRIES);
    }

    @Override
    public void performCleanup() {
        recoveryCodes.removeExpiredEntries();
    }

    /** A recovery code and its remaining tries, kept together so they cannot drift apart. */
    static final class RecoveryEntry {

        private final String code;
        private final AtomicInteger tries;

        RecoveryEntry(String code, int tries) {
            this.code = code;
            this.tries = new AtomicInteger(tries);
        }

        String getCode() {
            return code;
        }

        int getTries() {
            return tries.get();
        }

        void decrementTries() {
            tries.decrementAndGet();
        }
    }
}
