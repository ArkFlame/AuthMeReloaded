package fr.xephi.authme.data.captcha;

import fr.xephi.authme.initialization.HasCleanup;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.expiring.TimedCounter;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.concurrent.TimeUnit;

/**
 * Manager for the handling of captchas after too many failed login attempts.
 */
public class LoginCaptchaManager implements CaptchaManager, SettingsDependent, HasCleanup {

    private final TimedCounter<String> playerCounts;
    private final CaptchaCodeStorage captchaCodeStorage;

    private volatile boolean isEnabled;
    private volatile int threshold;

    @Inject
    LoginCaptchaManager(Settings settings) {
        // Note: Proper values are set in reload()
        this.captchaCodeStorage = new CaptchaCodeStorage(30, 4);
        this.playerCounts = new TimedCounter<>(9, TimeUnit.MINUTES);
        reload(settings);
    }

    /**
     * Increases the failure count for the given player.
     *
     * @param name the player's name
     */
    public void increaseLoginFailureCount(String name) {
        if (isEnabled) {
            playerCounts.increment(CaptchaCodeStorage.normalize(name));
        }
    }

    @Override
    public boolean isCaptchaRequired(String playerName) {
        return isEnabled && playerCounts.get(CaptchaCodeStorage.normalize(playerName)) >= threshold;
    }

    @Override
    public String getCaptchaCodeOrGenerateNew(String name) {
        return captchaCodeStorage.getCodeOrGenerateNew(name);
    }

    @Override
    public boolean checkCode(Player player, String code) {
        if (!isEnabled) {
            return false;
        }
        String nameLower = CaptchaCodeStorage.normalize(player.getName());
        boolean isCodeCorrect = captchaCodeStorage.checkCodeForNormalizedName(nameLower, code);
        if (isCodeCorrect) {
            playerCounts.remove(nameLower);
        }
        return isCodeCorrect;
    }

    /**
     * Clears every piece of captcha state for a player. Call when the player's session ends: it drops the
     * pending code and the failure count so a code from before the quit cannot be replayed on rejoin and
     * the player does not inherit a stale captcha requirement.
     *
     * @param name the player's name
     */
    public void clearCaptcha(String name) {
        String key = CaptchaCodeStorage.normalize(name);
        captchaCodeStorage.clearCodeForNormalizedName(key);
        playerCounts.remove(key);
    }

    /**
     * Resets the login count of the given player to 0.
     *
     * @param name the player's name
     */
    public void resetLoginFailureCount(String name) {
        // Clear unconditionally: a successful login must also drop counts accrued before the
        // captcha was temporarily disabled, or re-enabling it would demand a stale captcha.
        playerCounts.remove(CaptchaCodeStorage.normalize(name));
    }

    @Override
    public void reload(Settings settings) {
        // The code expiration and the failure count use the same timeout property.
        int expirationInMinutes = settings.getProperty(SecuritySettings.CAPTCHA_COUNT_MINUTES_BEFORE_RESET);
        captchaCodeStorage.setExpirationInMinutes(expirationInMinutes);
        int captchaLength = settings.getProperty(SecuritySettings.CAPTCHA_LENGTH);
        captchaCodeStorage.setCaptchaLength(captchaLength);
        playerCounts.setExpiration(expirationInMinutes, TimeUnit.MINUTES);

        isEnabled = settings.getProperty(SecuritySettings.ENABLE_LOGIN_FAILURE_CAPTCHA);
        threshold = settings.getProperty(SecuritySettings.MAX_LOGIN_TRIES_BEFORE_CAPTCHA);
    }

    @Override
    public void performCleanup() {
        playerCounts.removeExpiredEntries();
        captchaCodeStorage.removeExpiredEntries();
    }
}
