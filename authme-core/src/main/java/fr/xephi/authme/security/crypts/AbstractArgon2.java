package fr.xephi.authme.security.crypts;

import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

import java.util.Base64;
import java.util.regex.Pattern;

import static fr.xephi.authme.security.HashUtils.isEqual;

/**
 * Common implementation for Argon2 variants stored in the PHC string format.
 * <p>
 * Argon2 is a salted algorithm, but salt generation is handled internally and is not exposed
 * to the outside, so subclasses are treated as unsalted implementations.
 *
 * @see Argon2
 * @see Argon2Id
 */
public abstract class AbstractArgon2 extends UnsaltedMethod {

    private static final int ITERATIONS = 2;
    private static final int MEMORY_KB = 65536;
    private static final int PARALLELISM = 1;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 32;
    private static final Pattern DOLLAR_SPLITTER = Pattern.compile("\\$");
    private static final Pattern COMMA_SPLITTER = Pattern.compile(",");
    // Base64 codecs are immutable and thread-safe; withoutPadding() allocates, so build it once.
    private static final Base64.Encoder ENCODER = Base64.getEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getDecoder();
    /** Highest accepted memory cost (KiB) from a stored PHC string; generated hashes use 65,536 KiB. */
    private static final int MAX_MEMORY_KB = 262_144;
    /** Highest accepted iteration count from a stored PHC string; generated hashes use 2. */
    private static final int MAX_ITERATIONS = 16;
    /** Highest accepted parallelism from a stored PHC string; generated hashes use 1. */
    private static final int MAX_PARALLELISM = 16;
    /** Upper bound for the encoded salt and hash fields of a stored PHC string, in characters. */
    private static final int MAX_PART_LENGTH = 1024;

    /**
     * @return the PHC identifier, e.g. {@code argon2i}
     */
    protected abstract String getIdentifier();

    /**
     * @return the BouncyCastle {@link Argon2Parameters} type constant
     */
    protected abstract int getArgon2Type();

    @Override
    public String computeHash(String password) {
        byte[] salt = SaltBytes.random(SALT_BYTES);
        byte[] hash = derive(password.toCharArray(), salt, ITERATIONS, MEMORY_KB, PARALLELISM, HASH_BYTES);
        return "$" + getIdentifier() + "$v=19$m=" + MEMORY_KB + ",t=" + ITERATIONS + ",p=" + PARALLELISM
            + "$" + ENCODER.encodeToString(salt)
            + "$" + ENCODER.encodeToString(hash);
    }

    @Override
    public boolean comparePassword(String password, HashedPassword hashedPassword, String name) {
        String storedHash = hashedPassword.getHash();
        if (password == null || password.isEmpty() || storedHash == null) {
            return false;
        }
        String[] parts = DOLLAR_SPLITTER.split(storedHash);
        // Expected: ["", "<identifier>", "v=19", "m=65536,t=2,p=1", "<salt_b64>", "<hash_b64>"]
        if (parts.length != 6 || !getIdentifier().equals(parts[1])) {
            return false;
        }
        try {
            int[] params = parseParams(parts[3]); // m, t, p
            // Reject absurd parameters before BouncyCastle allocates memory or runs many rounds.
            // Argon2 requires memory of at least 8 KiB per lane.
            if (params[2] < 1 || params[2] > MAX_PARALLELISM
                || params[0] < 8 * params[2] || params[0] > MAX_MEMORY_KB
                || params[1] < 1 || params[1] > MAX_ITERATIONS
                || parts[4].isEmpty() || parts[4].length() > MAX_PART_LENGTH
                || parts[5].isEmpty() || parts[5].length() > MAX_PART_LENGTH) {
                return false;
            }
            byte[] salt = decodeNoPadding(parts[4]);
            byte[] expected = decodeNoPadding(parts[5]);
            byte[] computed = derive(password.toCharArray(), salt, params[1], params[0], params[2], expected.length);
            return isEqual(computed, expected);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private byte[] derive(char[] password, byte[] salt, int iterations, int memoryKb, int parallelism, int hashLen) {
        Argon2Parameters params = new Argon2Parameters.Builder(getArgon2Type())
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(iterations)
            .withMemoryAsKB(memoryKb)
            .withParallelism(parallelism)
            .withSalt(salt)
            .build();
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(params);
        byte[] result = new byte[hashLen];
        generator.generateBytes(password, result);
        return result;
    }

    /** Parses "m=65536,t=2,p=1" into [m, t, p]. */
    private static int[] parseParams(String paramStr) {
        int[] result = new int[3];
        for (String kv : COMMA_SPLITTER.split(paramStr)) {
            int separator = kv.indexOf('=');
            if (separator < 0) {
                throw new IllegalArgumentException("Invalid Argon2 parameter: " + kv);
            }
            String key = kv.substring(0, separator);
            int v = Integer.parseInt(kv.substring(separator + 1));
            switch (key) {
                case "m": result[0] = v; break;
                case "t": result[1] = v; break;
                case "p": result[2] = v; break;
                default: break;
            }
        }
        return result;
    }

    /** Decodes base64 without padding (the PHC format omits the padding characters). */
    private static byte[] decodeNoPadding(String s) {
        switch (s.length() % 4) {
            case 2: s += "=="; break;
            case 3: s += "="; break;
            default: break;
        }
        return DECODER.decode(s);
    }
}
