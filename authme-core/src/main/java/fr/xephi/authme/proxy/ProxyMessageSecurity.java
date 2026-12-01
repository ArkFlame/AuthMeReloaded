package fr.xephi.authme.proxy;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.UUID;

/**
 * HMAC signing and verification and secret generation for the proxy-to-backend plugin-message
 * channel. Shared by the Bungee and Velocity bridges; Java 8 compatible so it can live in core.
 */
public final class ProxyMessageSecurity {

    private static final String HMAC_ALGO = "HmacSHA256";
    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();
    /** SecureRandom is thread-safe; reusing it avoids re-seeding on every secret generation. */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    /** Mac is stateful and not thread-safe; the per-thread instance is dropped after each use. */
    private static final ThreadLocal<Mac> MAC = ThreadLocal.withInitial(() -> {
        try {
            return Mac.getInstance(HMAC_ALGO);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        }
    });

    private ProxyMessageSecurity() {
    }

    public static String computeHmac(String secret, String playerName, long timestamp, UUID verifiedPremiumUuid) {
        try {
            Mac mac = MAC.get();
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGO));
            return toHex(mac.doFinal(payload(playerName, timestamp, verifiedPremiumUuid)
                .getBytes(StandardCharsets.UTF_8)));
        } catch (InvalidKeyException e) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256", e);
        } finally {
            // Do not retain per-thread MAC state after use; drop the cached instance.
            MAC.remove();
        }
    }

    /**
     * Verifies a provided HMAC in constant time over explicit UTF-8 bytes. A missing secret or
     * signature always fails closed.
     *
     * @param secret the shared secret configured on both sides
     * @param playerName the signed player name
     * @param timestamp the signed timestamp
     * @param verifiedPremiumUuid the signed premium UUID, or null for an unverified player
     * @param providedHmac the signature from the message
     * @return true only if the signature matches the expected HMAC
     */
    public static boolean verifyHmac(String secret, String playerName, long timestamp,
                                     UUID verifiedPremiumUuid, String providedHmac) {
        if (secret == null || secret.trim().isEmpty()) {
            return false;
        }
        byte[] expected = computeHmac(secret, playerName, timestamp, verifiedPremiumUuid)
            .getBytes(StandardCharsets.UTF_8);
        byte[] actual = providedHmac == null
            ? new byte[0] : providedHmac.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    private static String payload(String playerName, long timestamp, UUID verifiedPremiumUuid) {
        return playerName + ":" + timestamp + ":" + (verifiedPremiumUuid == null ? "" : verifiedPremiumUuid);
    }

    /** Generates a new random secret for the proxy-to-backend HMAC channel. */
    public static String generateSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return toHex(bytes);
    }

    private static String toHex(byte[] bytes) {
        char[] chars = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            chars[i * 2] = HEX_DIGITS[(bytes[i] >> 4) & 0x0f];
            chars[i * 2 + 1] = HEX_DIGITS[bytes[i] & 0x0f];
        }
        return new String(chars);
    }
}
