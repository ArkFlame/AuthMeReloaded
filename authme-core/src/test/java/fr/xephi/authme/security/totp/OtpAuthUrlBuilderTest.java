package fr.xephi.authme.security.totp;

import com.warrenstrange.googleauth.GoogleAuthenticatorConfig;
import com.warrenstrange.googleauth.GoogleAuthenticatorConfig.GoogleAuthenticatorConfigBuilder;
import com.warrenstrange.googleauth.GoogleAuthenticatorKey;
import com.warrenstrange.googleauth.HmacHashFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Test for {@link OtpAuthUrlBuilder}.
 */
class OtpAuthUrlBuilderTest {

    private static final String SECRET = "JBSWY3DPEHPK3PXP";

    @Test
    void shouldBuildExactUrlForAsciiInput() {
        String url = OtpAuthUrlBuilder.buildTotpUrl("Example", "alice", key());

        assertThat(url, equalTo("otpauth://totp/Example:alice?secret=" + SECRET
            + "&issuer=Example&algorithm=SHA1&digits=6&period=30"));
    }

    @Test
    void shouldEncodeSpacesAsPathPercentAndQueryPlus() {
        String url = OtpAuthUrlBuilder.buildTotpUrl("My Server", "alice", key());

        assertThat(url, equalTo("otpauth://totp/My%20Server:alice?secret=" + SECRET
            + "&issuer=My+Server&algorithm=SHA1&digits=6&period=30"));
    }

    @Test
    void shouldKeepColonInAccountButRejectColonInIssuer() {
        assertThat(OtpAuthUrlBuilder.buildTotpUrl("Example", "a:b", key()),
            equalTo("otpauth://totp/Example:a:b?secret=" + SECRET
                + "&issuer=Example&algorithm=SHA1&digits=6&period=30"));

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> OtpAuthUrlBuilder.buildTotpUrl("Iss:uer", "alice", key()));
        assertThat(e.getMessage(), equalTo("Issuer cannot contain the ':' character."));
    }

    @Test
    void shouldEncodePlusAndReservedCharacters() {
        String url = OtpAuthUrlBuilder.buildTotpUrl("A+B", "a b+c:d@e/f%g", key());

        assertThat(url, equalTo("otpauth://totp/A+B:a%20b+c:d@e/f%25g?secret=" + SECRET
            + "&issuer=A%2BB&algorithm=SHA1&digits=6&period=30"));
    }

    @Test
    void shouldEncodeUnicodeAsUtf8() {
        String url = OtpAuthUrlBuilder.buildTotpUrl("Ünïcødé", "Jöhn Dœ", key());

        assertThat(url, equalTo("otpauth://totp/%C3%9Cn%C3%AFc%C3%B8d%C3%A9:J%C3%B6hn%20D%C5%93"
            + "?secret=" + SECRET
            + "&issuer=%C3%9Cn%C3%AFc%C3%B8d%C3%A9&algorithm=SHA1&digits=6&period=30"));
    }

    @Test
    void shouldHandleBlankIssuer() {
        String url = OtpAuthUrlBuilder.buildTotpUrl("", "alice", key());

        assertThat(url, equalTo("otpauth://totp/:alice?secret=" + SECRET
            + "&issuer=&algorithm=SHA1&digits=6&period=30"));
    }

    @Test
    void shouldOmitIssuerParameterWhenIssuerIsNull() {
        String url = OtpAuthUrlBuilder.buildTotpUrl(null, "alice", key());

        assertThat(url, equalTo("otpauth://totp/alice?secret=" + SECRET
            + "&algorithm=SHA1&digits=6&period=30"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void shouldRejectBlankAccount(String account) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> OtpAuthUrlBuilder.buildTotpUrl("Example", account, key()));
        assertThat(e.getMessage(), equalTo("Account name must not be empty."));
    }

    @Test
    void shouldReflectKeyConfiguration() {
        GoogleAuthenticatorConfig config = new GoogleAuthenticatorConfigBuilder()
            .setHmacHashFunction(HmacHashFunction.HmacSHA256)
            .setCodeDigits(8)
            .setTimeStepSizeInMillis(60_000L)
            .build();
        GoogleAuthenticatorKey key = new GoogleAuthenticatorKey.Builder(SECRET).setConfig(config).build();

        String url = OtpAuthUrlBuilder.buildTotpUrl("Example", "alice", key);

        assertThat(url, equalTo("otpauth://totp/Example:alice?secret=" + SECRET
            + "&issuer=Example&algorithm=SHA256&digits=8&period=60"));
    }

    @Test
    void shouldRoundTripThroughUriAndQueryParsing() throws Exception {
        String url = OtpAuthUrlBuilder.buildTotpUrl("My Server", "a b+c", key());

        URI uri = new URI(url);
        assertThat(uri.getScheme(), equalTo("otpauth"));
        assertThat(uri.getHost(), equalTo("totp"));
        assertThat(uri.getPath().substring(1), equalTo("My Server:a b+c"));

        Map<String, String> query = new HashMap<>();
        for (String pair : uri.getRawQuery().split("&")) {
            int separator = pair.indexOf('=');
            query.put(pair.substring(0, separator),
                URLDecoder.decode(pair.substring(separator + 1), "UTF-8"));
        }
        assertThat(query.get("secret"), equalTo(SECRET));
        assertThat(query.get("issuer"), equalTo("My Server"));
        assertThat(query.get("algorithm"), equalTo("SHA1"));
        assertThat(query.get("digits"), equalTo("6"));
        assertThat(query.get("period"), equalTo("30"));
    }

    private static GoogleAuthenticatorKey key() {
        return new GoogleAuthenticatorKey.Builder(SECRET)
            .setConfig(new GoogleAuthenticatorConfigBuilder().build())
            .build();
    }
}
