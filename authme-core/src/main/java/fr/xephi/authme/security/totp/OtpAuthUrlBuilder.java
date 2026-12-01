package fr.xephi.authme.security.totp;

import com.warrenstrange.googleauth.GoogleAuthenticatorConfig;
import com.warrenstrange.googleauth.GoogleAuthenticatorKey;
import com.warrenstrange.googleauth.HmacHashFunction;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Builds the {@code otpauth://totp/} URL for a TOTP key without the Apache HTTPClient-based
 * {@code GoogleAuthenticatorQRGenerator}, so the bundled jar no longer needs that HTTP stack.
 *
 * <p>The output is byte-for-byte identical to {@code getOtpAuthTotpURL}: the path is percent-encoded
 * like a URI path ({@code %20} for spaces, {@code +} left as-is) and the query values are
 * form-encoded ({@code +} for spaces).
 */
final class OtpAuthUrlBuilder {

    private static final String UTF_8 = StandardCharsets.UTF_8.name();

    private OtpAuthUrlBuilder() {
    }

    static String buildTotpUrl(String issuer, String account, GoogleAuthenticatorKey key) {
        String label = formatLabel(issuer, account);
        GoogleAuthenticatorConfig config = key.getConfig();
        StringBuilder url = new StringBuilder(128)
            .append("otpauth://totp")
            .append(encodePath(label))
            .append("?secret=").append(encodeQueryValue(key.getKey()));
        if (issuer != null) {
            url.append("&issuer=").append(encodeQueryValue(issuer));
        }
        return url.append("&algorithm=").append(algorithmName(config.getHmacHashFunction()))
            .append("&digits=").append(config.getCodeDigits())
            .append("&period=").append(config.getTimeStepSizeInMillis() / 1000L)
            .toString();
    }

    private static String formatLabel(String issuer, String account) {
        if (account == null || account.trim().isEmpty()) {
            throw new IllegalArgumentException("Account name must not be empty.");
        }
        if (issuer == null) {
            return account;
        }
        if (issuer.contains(":")) {
            throw new IllegalArgumentException("Issuer cannot contain the ':' character.");
        }
        return issuer + ":" + account;
    }

    /** Percent-encodes a label as a URI path, matching the former URIBuilder output. */
    private static String encodePath(String label) {
        try {
            return new URI(null, null, "/" + label, null).toASCIIString();
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Cannot encode TOTP label", e);
        }
    }

    /** Form-encodes a query value: spaces become {@code +} and {@code +} becomes {@code %2B}. */
    private static String encodeQueryValue(String value) {
        try {
            return URLEncoder.encode(value, UTF_8);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 encoding not supported", e);
        }
    }

    private static String algorithmName(HmacHashFunction function) {
        switch (function) {
            case HmacSHA1:
                return "SHA1";
            case HmacSHA256:
                return "SHA256";
            case HmacSHA512:
                return "SHA512";
            default:
                throw new IllegalArgumentException("Unknown algorithm " + function);
        }
    }
}
