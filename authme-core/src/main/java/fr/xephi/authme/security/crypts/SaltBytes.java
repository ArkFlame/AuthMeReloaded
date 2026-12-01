package fr.xephi.authme.security.crypts;

import java.security.SecureRandom;

/**
 * Shared helper for generating the random bytes used as a cryptographic salt.
 */
final class SaltBytes {

    /** {@link SecureRandom} is thread-safe; sharing one avoids seeding a generator for every hash. */
    private static final SecureRandom SHARED_RANDOM = new SecureRandom();

    private SaltBytes() {
    }

    /**
     * Generates {@code count} random bytes with the shared secure random generator.
     *
     * @param count the number of bytes to generate
     * @return the random bytes
     */
    static byte[] random(int count) {
        return random(count, SHARED_RANDOM);
    }

    /**
     * Generates {@code count} random bytes with the given secure random generator.
     *
     * @param count the number of bytes to generate
     * @param random the generator to draw from
     * @return the random bytes
     */
    static byte[] random(int count, SecureRandom random) {
        byte[] result = new byte[count];
        random.nextBytes(result);
        return result;
    }
}
