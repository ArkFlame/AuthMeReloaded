package fr.xephi.authme.security.totp;

import com.google.common.primitives.Ints;
import com.warrenstrange.googleauth.GoogleAuthenticator;
import com.warrenstrange.googleauth.GoogleAuthenticatorKey;
import com.warrenstrange.googleauth.IGoogleAuthenticator;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.initialization.HasCleanup;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PluginSettings;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import static fr.xephi.authme.util.Utils.MILLIS_PER_MINUTE;

/**
 * Provides TOTP functions (wrapping a third-party TOTP implementation).
 */
public class TotpAuthenticator implements HasCleanup {

    private static final int MAX_USED_CODES = 10_000;

    private final IGoogleAuthenticator authenticator;
    private final Settings settings;
    private final ReplayCache usedCodes = new ReplayCache(MAX_USED_CODES, 5 * MILLIS_PER_MINUTE);

    @Inject
    TotpAuthenticator(Settings settings) {
        this.authenticator = createGoogleAuthenticator();
        this.settings = settings;
    }

    /**
     * @return new Google Authenticator instance
     */
    protected IGoogleAuthenticator createGoogleAuthenticator() {
        return new GoogleAuthenticator();
    }

    /**
     * Normalizes a player name for use as a key in the TOTP caches.
     *
     * @param playerName the player name
     * @return the name in lowercase, using the root locale
     */
    static String normalizePlayerName(String playerName) {
        return playerName.toLowerCase(Locale.ROOT);
    }

    public boolean checkCode(PlayerAuth auth, String totpCode) {
        return checkCode(auth.getNickname(), auth.getTotpKey(), totpCode);
    }

    /**
     * Returns whether the given input code matches for the provided TOTP key.
     *
     * @param playerName the player name
     * @param totpKey the key to check with
     * @param inputCode the input code to verify
     * @return true if code is valid, false otherwise
     */
    public boolean checkCode(String playerName, String totpKey, String inputCode) {
        if (playerName == null) {
            return false;
        }
        Integer totpCode = parseCode(totpKey, inputCode);
        if (totpCode == null) {
            return false;
        }
        String nameLower = normalizePlayerName(playerName);
        // Fast reject before the expensive HMAC; both checks use explicit expiry.
        if (usedCodes.contains(nameLower, totpCode)) {
            return false;
        }
        if (!authenticator.authorize(totpKey, totpCode)) {
            return false;
        }
        // Atomic claim: concurrent checks may run the HMAC in parallel, but only one may accept.
        return usedCodes.claim(nameLower, totpCode);
    }
    /**
     * Parses a numeric TOTP code, returning null for absent/invalid input or a missing key.
     * Guarding here keeps malformed client input from throwing out of the login path.
     *
     * @param totpKey the key to check with
     * @param inputCode the raw code supplied by the player
     * @return the parsed code, or null if it cannot be verified
     */
    private static Integer parseCode(String totpKey, String inputCode) {
        if (totpKey == null || inputCode == null) {
            return null;
        }
        return Ints.tryParse(inputCode);
    }

    /**
     * Verifies a code without recording it in the login replay cache. Used when confirming a newly
     * generated (not yet installed) secret, so the same still-valid code remains usable at login.
     *
     * @param totpKey the key to check with
     * @param inputCode the input code to verify
     * @return true if code is valid, false otherwise
     */
    public boolean isValidCode(String totpKey, String inputCode) {
        Integer totpCode = parseCode(totpKey, inputCode);
        return totpCode != null && authenticator.authorize(totpKey, totpCode);
    }

    /**
     * Generates a new TOTP secret and returns it together with the {@code otpauth://} URI for the
     * authenticator app. The URI is returned as-is and never sent to a third party: the secret must
     * stay on the server, so there is no remote QR rendering.
     *
     * @param player the player to generate the key for
     * @return the new key and its local {@code otpauth://} URI
     */
    public TotpGenerationResult generateTotpKey(Player player) {
        GoogleAuthenticatorKey credentials = authenticator.createCredentials();
        // The otpauth label is "issuer:account", so the issuer must not contain a colon
        String issuer = settings.getProperty(PluginSettings.SERVER_NAME).replace(':', '-');
        String otpAuthUrl = OtpAuthUrlBuilder.buildTotpUrl(issuer, player.getName(), credentials);
        return new TotpGenerationResult(credentials.getKey(), otpAuthUrl);
    }

    @Override
    public void performCleanup() {
        usedCodes.removeExpiredEntries();
    }

    /**
     * Bounded thread-safe cache of accepted codes. Entries carry an absolute expiry, so a code
     * recorded long ago can never block a new attempt, and the cache cannot grow without limit.
     */
    static final class ReplayCache {

        private final ConcurrentMap<CodeKey, CacheEntry> entries = new ConcurrentHashMap<>();
        private final AtomicLong sequence = new AtomicLong();
        private final int maxEntries;
        private final long expirationMillis;
        private final LongSupplier clock;

        ReplayCache(int maxEntries, long expirationMillis) {
            this(maxEntries, expirationMillis, System::currentTimeMillis);
        }

        ReplayCache(int maxEntries, long expirationMillis, LongSupplier clock) {
            this.maxEntries = maxEntries;
            this.expirationMillis = expirationMillis;
            this.clock = clock;
        }

        boolean contains(String playerName, int code) {
            CacheEntry entry = entries.get(new CodeKey(playerName, code));
            return entry != null && entry.expiration > clock.getAsLong();
        }

        /**
         * Records the code unless it is still within its replay window. The computation is atomic
         * for a given player and code, so exactly one concurrent caller may claim it.
         *
         * @return true if the code was recorded by this call
         */
        boolean claim(String playerName, int code) {
            long now = clock.getAsLong();
            evictIfNeeded(now);
            boolean[] claimed = new boolean[1];
            entries.compute(new CodeKey(playerName, code), (key, existing) -> {
                if (existing != null && existing.expiration > now) {
                    return existing;
                }
                claimed[0] = true;
                return new CacheEntry(now + expirationMillis, sequence.getAndIncrement());
            });
            return claimed[0];
        }

        void removeExpiredEntries() {
            long now = clock.getAsLong();
            entries.entrySet().removeIf(entry -> entry.getValue().expiration <= now);
        }

        int size() {
            return entries.size();
        }

        private void evictIfNeeded(long now) {
            if (entries.size() < maxEntries) {
                return;
            }
            removeExpiredEntries();
            if (entries.size() < maxEntries) {
                return;
            }
            // At capacity, discard the oldest entry (earliest expiry, then earliest insertion),
            // which minimizes the chance of a still-valid code being accepted twice.
            entries.entrySet().stream()
                .min(Comparator
                    .comparingLong((Map.Entry<CodeKey, CacheEntry> entry) -> entry.getValue().expiration)
                    .thenComparingLong(entry -> entry.getValue().sequence))
                .map(Map.Entry::getKey)
                .ifPresent(entries::remove);
        }

        private static final class CacheEntry {

            private final long expiration;
            private final long sequence;

            CacheEntry(long expiration, long sequence) {
                this.expiration = expiration;
                this.sequence = sequence;
            }
        }
    }

    private static final class CodeKey {

        private final String playerName;
        private final int code;

        CodeKey(String playerName, int code) {
            this.playerName = playerName;
            this.code = code;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof CodeKey)) {
                return false;
            }
            CodeKey that = (CodeKey) other;
            return code == that.code && playerName.equals(that.playerName);
        }

        @Override
        public int hashCode() {
            return 31 * playerName.hashCode() + code;
        }
    }

    /**
     * Result of TOTP key generation.
     *
     * <p>{@link #getAuthenticatorQrCodeUrl()} keeps its historical name for compatibility but now
     * returns the local {@code otpauth://} URI instead of a link to a remote QR rendering service.
     */
    public static final class TotpGenerationResult {
        private final String totpKey;
        private final String authenticatorQrCodeUrl;

        public TotpGenerationResult(String totpKey, String authenticatorQrCodeUrl) {
            this.totpKey = totpKey;
            this.authenticatorQrCodeUrl = authenticatorQrCodeUrl;
        }

        public String getTotpKey() {
            return totpKey;
        }

        public String getAuthenticatorQrCodeUrl() {
            return authenticatorQrCodeUrl;
        }
    }
}
