package fr.xephi.authme.security.crypts;

import fr.xephi.authme.util.RandomStringUtils;
import org.bouncycastle.crypto.generators.OpenBSDBCrypt;

import java.util.Arrays;

import static fr.xephi.authme.security.HashUtils.isValidBcryptHash;

/**
 * Wraps BouncyCastle's {@link OpenBSDBCrypt} and provides methods suitable for use in AuthMe.
 */
public class BCryptHasher {

    /** Number of bytes in a BCrypt salt (not encoded). */
    public static final int BYTES_IN_SALT = 16;
    /** Number of characters of the salt in its radix64-encoded form. */
    public static final int SALT_LENGTH_ENCODED = 22;

    /** Highest accepted log2 cost. Cost 17 is ~65k rounds; anything above is too slow for a login thread. */
    public static final int MAX_COST = 17;

    private final String version;
    private final int costFactor;

    /**
     * Constructor.
     *
     * @param version the BCrypt version string ("2a" or "2y")
     * @param costFactor the log2 cost factor to use
     */
    public BCryptHasher(String version, int costFactor) {
        this.version = version;
        this.costFactor = costFactor;
    }

    public HashedPassword hash(String password) {
        return new HashedPassword(hashWithRawSalt(password, SaltBytes.random(BYTES_IN_SALT)));
    }

    public String hashWithRawSalt(String password, byte[] rawSalt) {
        return OpenBSDBCrypt.generate(version, password.toCharArray(), rawSalt, costFactor);
    }

    /**
     * Verifies that the given password is correct for the provided BCrypt hash.
     *
     * @param password the password to check with
     * @param hash the hash to check against
     * @return true if the password matches the hash, false otherwise
     */
    public static boolean comparePassword(String password, String hash) {
        if (password == null || password.isEmpty() || !isValidBcryptHash(hash) || !hasValidCost(hash)) {
            return false;
        }
        try {
            return OpenBSDBCrypt.checkPassword(hash, password.toCharArray());
        } catch (IllegalArgumentException e) {
            // A length/prefix-valid but non-BCrypt-base64 salt makes bcprov throw; treat as non-matching.
            return false;
        }
    }

    /**
     * Verifies that the given password is correct for the provided {@link HashedPassword}.
     *
     * @param hashedPassword the hashed password to check against
     * @param password the password to check with
     * @return true if the password matches the hash, false otherwise
     */
    public static boolean comparePassword(HashedPassword hashedPassword, String password) {
        if (password == null || password.isEmpty()) {
            return false;
        }
        return comparePassword(password, hashedPassword.getHash());
    }

    /**
     * Validates the version and cost embedded in a BCrypt hash. {@link #isValidBcryptHash(String)} only
     * checks the prefix and length, so a tampered hash could otherwise request an arbitrary log2 cost and
     * keep the server busy for an unbounded time.
     *
     * @param hash a hash already checked by {@link #isValidBcryptHash(String)}
     * @return true if the version is supported and the cost is within the accepted 4-17 range
     */
    private static boolean hasValidCost(String hash) {
        // Layout: $2a$08$<22 salt chars><31 hash chars>; version is at index 2, cost at indexes 4-5.
        if (hash.charAt(3) != '$') {
            return false;
        }
        char version = hash.charAt(2);
        if (version != 'a' && version != 'b' && version != 'y') {
            return false;
        }
        char tens = hash.charAt(4);
        char ones = hash.charAt(5);
        if (tens < '0' || tens > '9' || ones < '0' || ones > '9') {
            return false;
        }
        int cost = (tens - '0') * 10 + (ones - '0');
        return cost >= 4 && cost <= MAX_COST;
    }

    /**
     * Generates a salt for usage in BCrypt. The returned salt is not yet encoded.
     *
     * @return the salt for a BCrypt hash
     */
    public static String generateSalt() {
        return RandomStringUtils.generateLowerUpper(BYTES_IN_SALT);
    }

    // BCrypt modified-base64 alphabet (OpenBSD variant)
    private static final byte[] B64_INDEX;
    static {
        B64_INDEX = new byte[128];
        Arrays.fill(B64_INDEX, (byte) -1);
        String table = "./ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        for (int i = 0; i < table.length(); i++) {
            B64_INDEX[table.charAt(i)] = (byte) i;
        }
    }

    /**
     * Decodes a BCrypt-modified-base64 encoded salt (22 chars) into raw bytes (16 bytes).
     * The BCrypt alphabet differs from standard base64 and uses a slightly different character set.
     *
     * @param saltB64 the 22-character BCrypt-base64 encoded salt
     * @return 16 raw salt bytes
     */
    public static byte[] decodeSalt(String saltB64) {
        byte[] out = new byte[BYTES_IN_SALT];
        for (int i = 0, j = 0; i < saltB64.length() - 1 && j < BYTES_IN_SALT; ) {
            int c0 = b64Char(saltB64, i++);
            int c1 = b64Char(saltB64, i++);
            out[j++] = (byte) ((c0 << 2) | (c1 >> 4));
            if (j >= BYTES_IN_SALT || i >= saltB64.length()) break;
            int c2 = b64Char(saltB64, i++);
            out[j++] = (byte) (((c1 & 0x0f) << 4) | (c2 >> 2));
            if (j >= BYTES_IN_SALT || i >= saltB64.length()) break;
            int c3 = b64Char(saltB64, i++);
            out[j++] = (byte) (((c2 & 0x03) << 6) | c3);
        }
        return out;
    }

    private static int b64Char(String s, int pos) {
        char c = s.charAt(pos);
        int v = (c < 128) ? B64_INDEX[c] : -1;
        if (v == -1) {
            throw new IllegalArgumentException("Invalid BCrypt base64 character '" + c + "'");
        }
        return v;
    }
}
