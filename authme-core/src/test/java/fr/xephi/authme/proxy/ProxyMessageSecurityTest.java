package fr.xephi.authme.proxy;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Focused tests for the shared proxy HMAC signing and constant-time verification. */
class ProxyMessageSecurityTest {

    private static final String SECRET = "shared-secret";
    private static final String TYPE = ProxyMessageType.PERFORM_LOGIN.id();
    private static final long TIMESTAMP = 1_700_000_000_000L;
    private static final UUID PREMIUM_UUID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Test
    void shouldRoundTripValidPerformLogin() {
        String hmac = ProxyMessageSecurity.computeHmac(SECRET, "Notch", TIMESTAMP, PREMIUM_UUID);
        byte[] payload = ProxyMessages.performLogin(TYPE, "Notch", TIMESTAMP, PREMIUM_UUID, hmac);

        ProxyMessages.PerformLogin parsed = ProxyMessages.parsePerformLogin(payload);
        assertEquals("Notch", parsed.playerName());
        assertEquals(TIMESTAMP, parsed.timestamp());
        assertEquals(PREMIUM_UUID, parsed.verifiedPremiumUuid());
        assertEquals(hmac, parsed.hmac());
        assertTrue(ProxyMessageSecurity.verifyHmac(SECRET, parsed.playerName(), parsed.timestamp(),
            parsed.verifiedPremiumUuid(), parsed.hmac()));
    }

    @Test
    void shouldRejectTamperedPayload() {
        String hmac = ProxyMessageSecurity.computeHmac(SECRET, "Notch", TIMESTAMP, PREMIUM_UUID);
        byte[] payload = ProxyMessages.performLogin(TYPE, "Notch", TIMESTAMP, PREMIUM_UUID, hmac);

        ProxyMessages.PerformLogin parsed = ProxyMessages.parsePerformLogin(
            replaceOnce(payload, "Notch".getBytes(StandardCharsets.UTF_8),
                "Netch".getBytes(StandardCharsets.UTF_8)));
        assertEquals("Netch", parsed.playerName());
        assertEquals(hmac, parsed.hmac());
        assertFalse(ProxyMessageSecurity.verifyHmac(SECRET, parsed.playerName(), parsed.timestamp(),
            parsed.verifiedPremiumUuid(), parsed.hmac()));
    }

    @Test
    void shouldRejectMissingOrBlankSignature() {
        String hmac = ProxyMessageSecurity.computeHmac(SECRET, "Notch", TIMESTAMP, null);
        assertFalse(ProxyMessageSecurity.verifyHmac(SECRET, "Notch", TIMESTAMP, null, null));
        assertFalse(ProxyMessageSecurity.verifyHmac(SECRET, "Notch", TIMESTAMP, null, ""));
        assertFalse(ProxyMessageSecurity.verifyHmac(SECRET, "Notch", TIMESTAMP, null, "   "));
        assertTrue(ProxyMessageSecurity.verifyHmac(SECRET, "Notch", TIMESTAMP, null, hmac));
    }

    @Test
    void shouldRejectMissingSecretOrWrongFields() {
        String hmac = ProxyMessageSecurity.computeHmac(SECRET, "Notch", TIMESTAMP, PREMIUM_UUID);
        assertFalse(ProxyMessageSecurity.verifyHmac(null, "Notch", TIMESTAMP, PREMIUM_UUID, hmac));
        assertFalse(ProxyMessageSecurity.verifyHmac("", "Notch", TIMESTAMP, PREMIUM_UUID, hmac));
        assertFalse(ProxyMessageSecurity.verifyHmac("other-secret", "Notch", TIMESTAMP, PREMIUM_UUID, hmac));
        assertFalse(ProxyMessageSecurity.verifyHmac(SECRET, "Notch", TIMESTAMP + 1, PREMIUM_UUID, hmac));
        assertFalse(ProxyMessageSecurity.verifyHmac(SECRET, "Notch", TIMESTAMP, null, hmac));
    }

    @Test
    void shouldUseExplicitUtf8ForSignedPayload() throws Exception {
        String name = "N\u00f6tch";
        String message = name + ":" + TIMESTAMP + ":" + PREMIUM_UUID;
        assertEquals(referenceHmac(SECRET, message),
            ProxyMessageSecurity.computeHmac(SECRET, name, TIMESTAMP, PREMIUM_UUID));
    }

    @Test
    void shouldClearThreadLocalMacAfterCompute() throws Exception {
        Field field = ProxyMessageSecurity.class.getDeclaredField("MAC");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        ThreadLocal<Mac> macLocal = (ThreadLocal<Mac>) field.get(null);

        Mac before = macLocal.get();
        ProxyMessageSecurity.computeHmac(SECRET, "Notch", TIMESTAMP, PREMIUM_UUID);
        try {
            assertNotSame(before, macLocal.get(),
                "the cached MAC must be removed after computeHmac");
        } finally {
            macLocal.remove();
        }
    }

    private static String referenceHmac(String secret, String message) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        StringBuilder result = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            result.append(Character.forDigit((b >> 4) & 0x0f, 16));
            result.append(Character.forDigit(b & 0x0f, 16));
        }
        return result.toString();
    }

    private static byte[] replaceOnce(byte[] payload, byte[] from, byte[] to) {
        assertEquals(from.length, to.length, "fixture must preserve the UTF length prefix");
        for (int i = 0; i <= payload.length - from.length; i++) {
            boolean matches = true;
            for (int j = 0; j < from.length; j++) {
                if (payload[i + j] != from[j]) {
                    matches = false;
                    break;
                }
            }
            if (matches) {
                byte[] result = payload.clone();
                System.arraycopy(to, 0, result, i, to.length);
                return result;
            }
        }
        throw new AssertionError("Signed name not found in payload");
    }
}
