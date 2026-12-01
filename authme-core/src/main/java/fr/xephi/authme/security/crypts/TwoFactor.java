package fr.xephi.authme.security.crypts;

import com.google.common.escape.Escaper;
import com.google.common.io.BaseEncoding;
import com.google.common.net.UrlEscapers;
import com.google.common.primitives.Ints;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.security.crypts.description.HasSalt;
import fr.xephi.authme.security.crypts.description.Recommendation;
import fr.xephi.authme.security.crypts.description.SaltType;
import fr.xephi.authme.security.crypts.description.Usage;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/**
 * Two factor authentication.
 *
 * @see <a href="http://thegreyblog.blogspot.com/2011/12/google-authenticator-using-it-in-your.html">Original source</a>
 */
@Recommendation(Usage.DOES_NOT_WORK)
@HasSalt(SaltType.NONE)
public class TwoFactor extends UnsaltedMethod {

    private static final int SCRET_BYTE = 10;
    private static final int SCRATCH_CODES = 5;
    private static final int BYTES_PER_SCRATCH_CODE = 4;

    private static final int TIME_PRECISION = 3;
    private static final String CRYPTO_ALGO = "HmacSHA1";
    
    private final ConsoleLogger logger = ConsoleLoggerFactory.get(TwoFactor.class);

    /**
     * Creates a link to a QR barcode with the provided secret.
     *
     * @param user the player's name
     * @param host the server host
     * @param secret the TOTP secret
     * @return URL leading to a QR code
     */
    public static String getQrBarcodeUrl(String user, String host, String secret) {
        String format = "https://www.google.com/chart?chs=130x130&chld=M%%7C0&cht=qr&chl="
                + "otpauth://totp/"
                + "%s@%s%%3Fsecret%%3D%s";
        Escaper urlEscaper = UrlEscapers.urlFragmentEscaper();
        return String.format(format, urlEscaper.escape(user), urlEscaper.escape(host), secret);
    }

    @Override
    public String computeHash(String password) {
        byte[] buffer = SaltBytes.random(SCRET_BYTE + SCRATCH_CODES * BYTES_PER_SCRATCH_CODE);

        // Getting the key and converting it to Base32
        byte[] secretKey = Arrays.copyOf(buffer, SCRET_BYTE);
        return BaseEncoding.base32().encode(secretKey);
    }

    @Override
    public boolean comparePassword(String password, HashedPassword hashedPassword, String name) {
        if (password == null || password.isEmpty()) {
            return false;
        }
        try {
            return checkPassword(hashedPassword.getHash(), password);
        } catch (Exception e) {
            logger.logException("Failed to verify two auth code:", e);
            return false;
        }
    }

    private boolean checkPassword(String secretKey, String userInput)
            throws NoSuchAlgorithmException, InvalidKeyException {
        Integer code = Ints.tryParse(userInput);
        if (code == null) {
            //code is not an integer
            return false;
        }

        long currentTime = System.currentTimeMillis() / 30_000L;
        return checkCode(secretKey, code, currentTime);
    }

    private boolean checkCode(String secret, long code, long t) throws NoSuchAlgorithmException, InvalidKeyException {
        byte[] decodedKey = BaseEncoding.base32().decode(secret);
        Mac mac = Mac.getInstance(CRYPTO_ALGO);
        mac.init(new SecretKeySpec(decodedKey, CRYPTO_ALGO));

        // Window is used to check codes generated in the near past.
        // You can use this value to tune how far you're willing to go.
        for (int i = -TIME_PRECISION; i <= TIME_PRECISION; ++i) {
            long hash = verifyCode(mac, t + i);

            if (codesEqual(hash, code)) {
                return true;
            }
        }

        // The validation code is invalid.
        return false;
    }

    /**
     * Compares the generated code with the user input in constant time over their encoded bytes.
     *
     * @param expected the code computed from the secret and time window
     * @param provided the code supplied by the player
     * @return true if both encode the same code
     */
    static boolean codesEqual(long expected, long provided) {
        return MessageDigest.isEqual(
            Long.toString(expected).getBytes(StandardCharsets.US_ASCII),
            Long.toString(provided).getBytes(StandardCharsets.US_ASCII));
    }

    private static int verifyCode(Mac mac, long t) {
        byte[] data = new byte[8];
        long value = t;
        for (int i = 8; i-- > 0; value >>>= 8) {
            data[i] = (byte) value;
        }

        byte[] hash = mac.doFinal(data);

        int offset = hash[20 - 1] & 0xF;

        // We're using a long because Java hasn't got unsigned int.
        long truncatedHash = 0;
        for (int i = 0; i < 4; ++i) {
            truncatedHash <<= 8;
            // We are dealing with signed bytes:
            // we just keep the first byte.
            truncatedHash |= (hash[offset + i] & 0xFF);
        }

        truncatedHash &= 0x7FFF_FFFF;
        truncatedHash %= 1_000_000;

        return (int) truncatedHash;
    }
}
