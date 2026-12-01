package fr.xephi.authme.security.crypts;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.security.crypts.description.Recommendation;
import fr.xephi.authme.security.crypts.description.Usage;
import fr.xephi.authme.settings.Settings;
import org.bouncycastle.util.encoders.DecoderException;
import org.bouncycastle.util.encoders.Hex;

import javax.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Recommendation(Usage.RECOMMENDED)
public class Pbkdf2 extends AbstractPbkdf2 {

    private static final int DEFAULT_ROUNDS = 10_000;
    private final ConsoleLogger logger = ConsoleLoggerFactory.get(Pbkdf2.class);

    @Inject
    Pbkdf2(Settings settings) {
        super(settings, DEFAULT_ROUNDS);
    }

    @Override
    public String computeHash(String password, String salt, String name) {
        return hashPrefix("pbkdf2_sha256", numberOfRounds, salt)
            + Hex.toHexString(deriveKey(password, salt.getBytes(StandardCharsets.UTF_8), numberOfRounds, 64,
                StandardCharsets.UTF_8)).toUpperCase(Locale.ROOT);
    }

    @Override
    public boolean comparePassword(String password, HashedPassword hashedPassword, String unusedName) {
        HashParts parts = parseHash(hashedPassword, logger, "Pbkdf2");
        if (parts == null) {
            return false;
        }
        // This variant encodes a 64-byte key as 128 hex chars. Django's base64 form cannot match this
        // shape, so the shared pbkdf2_sha256 prefix dispatches here before any key derivation runs.
        if (!isCompatibleHash(parts.getHash())) {
            return false;
        }
        try {
            byte[] expectedKey = Hex.decode(parts.getHash());
            return verifyKey(password, parts.getSalt().getBytes(StandardCharsets.UTF_8),
                parts.getIterations(), expectedKey, StandardCharsets.UTF_8);
        } catch (DecoderException e) {
            return false;
        }
    }

    /**
     * Returns whether the stored hash field has the 128-hex-char shape this variant produces. The other
     * PBKDF2 variant shares the {@code pbkdf2_sha256} prefix but encodes a base64 hash, so this cheap check
     * lets a login attempt skip key derivation for hashes this variant cannot have written.
     *
     * @param storedHash the hash field of a stored password
     * @return true if the field is 128 hexadecimal characters
     */
    static boolean isCompatibleHash(String storedHash) {
        return storedHash != null && storedHash.length() == 128 && isHex(storedHash);
    }

    private static boolean isHex(String value) {
        for (int i = 0; i < value.length(); ++i) {
            char c = value.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int getSaltLength() {
        return 16;
    }

}
