package fr.xephi.authme.data.captcha;

import fr.xephi.authme.util.RandomStringUtils;
import fr.xephi.authme.util.expiring.ExpiringMap;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Primitive service for storing captcha codes.
 */
public class CaptchaCodeStorage {

    /** Map of captcha codes (with player name as key, case-insensitive). */
    private final ExpiringMap<String, String> captchaCodes;
    /** Serializes code generation and validation so a code cannot be issued or accepted twice. */
    private final Object codeLock = new Object();
    /** Number of characters newly generated captcha codes should have. Written by reload, read on login threads. */
    private volatile int captchaLength;

    /**
     * Returns the case-insensitive key used for a player's captcha code.
     *
     * @param name the player's name
     * @return the normalized name
     */
    static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * Constructor.
     *
     * @param expirationInMinutes minutes after which a saved captcha code expires
     * @param captchaLength the number of characters a captcha code should have
     */
    public CaptchaCodeStorage(long expirationInMinutes, int captchaLength) {
        this.captchaCodes = new ExpiringMap<>(expirationInMinutes, TimeUnit.MINUTES);
        this.captchaLength = captchaLength;
    }

    /**
     * Sets the expiration of captcha codes.
     *
     * @param expirationInMinutes minutes after which a saved captcha code expires
     */
    public void setExpirationInMinutes(long expirationInMinutes) {
        captchaCodes.setExpiration(expirationInMinutes, TimeUnit.MINUTES);
    }

    /**
     * Sets the captcha length.
     *
     * @param captchaLength number of characters a captcha code should have
     */
    public void setCaptchaLength(int captchaLength) {
        this.captchaLength = captchaLength;
    }

    /**
     * Returns the stored captcha for the player or generates and saves a new one.
     *
     * @param name the player's name
     * @return the code the player is required to enter
     */
    public String getCodeOrGenerateNew(String name) {
        String key = normalize(name);
        synchronized (codeLock) {
            String code = captchaCodes.get(key);
            // Pass the already normalized key so no second lowercase string is allocated.
            return code == null ? generateCode(key) : code;
        }
    }

    /**
     * Generates a code for the given normalized key and returns it.
     *
     * @param key the normalized name of the player to generate a code for
     * @return the generated code
     */
    private String generateCode(String key) {
        String code = RandomStringUtils.generate(captchaLength);
        captchaCodes.put(key, code);
        return code;
    }

    /**
     * Checks a code against the entry for an already normalized name. Upon success, the saved captcha code is
     * removed from storage; upon failure, a new code is generated.
     *
     * @param key the normalized name of the player to check
     * @param code the supplied code
     * @return true if the code matches, false otherwise
     */
    boolean checkCodeForNormalizedName(String key, String code) {
        synchronized (codeLock) {
            String savedCode = captchaCodes.get(key);
            if (savedCode != null && savedCode.equalsIgnoreCase(code)) {
                captchaCodes.remove(key);
                return true;
            }
            generateCode(key);
            return false;
        }
    }

    /**
     * Discards any pending code for an already normalized name. Used when a player's session ends so a code
     * issued before the quit cannot be replayed after the player rejoins.
     *
     * @param key the normalized name of the player
     */
    void clearCodeForNormalizedName(String key) {
        synchronized (codeLock) {
            captchaCodes.remove(key);
        }
    }

    public void removeExpiredEntries() {
        captchaCodes.removeExpiredEntries();
    }
}
