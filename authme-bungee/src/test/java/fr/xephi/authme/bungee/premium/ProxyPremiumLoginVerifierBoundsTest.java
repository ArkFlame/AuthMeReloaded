package fr.xephi.authme.bungee.premium;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies that handshake floods cannot grow the verifier caches without limit. */
class ProxyPremiumLoginVerifierBoundsTest {

    @Test
    void shouldBoundPendingVerifications() throws Exception {
        ProxyPremiumLoginVerifier verifier = new ProxyPremiumLoginVerifier("bounds", message -> { });
        try {
            for (int i = 0; i < 300; ++i) {
                verifier.startVerification("conn" + i, "player" + i, null, false);
            }
            assertEquals(256, map(verifier, "pending").size());
        } finally {
            verifier.shutdown();
        }
    }

    @Test
    void shouldBoundVerifiedSessions() throws Exception {
        ProxyPremiumLoginVerifier verifier = new ProxyPremiumLoginVerifier("bounds", message -> { });
        try {
            for (int i = 0; i < 300; ++i) {
                verifier.storeVerified("player" + i, UUID.randomUUID());
            }
            assertEquals(256, map(verifier, "verified").size());
        } finally {
            verifier.shutdown();
        }
    }

    private static Map<?, ?> map(ProxyPremiumLoginVerifier verifier, String name) throws Exception {
        Field field = ProxyPremiumLoginVerifier.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<?, ?>) field.get(verifier);
    }
}
