package fr.xephi.authme.velocity.premium;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies that premium verification floods cannot grow the cache without limit. */
class ProxyPremiumLoginVerifierBoundsTest {

    @Test
    void shouldBoundVerifiedSessions() throws Exception {
        ProxyPremiumLoginVerifier verifier = new ProxyPremiumLoginVerifier(message -> { });
        for (int i = 0; i < 300; ++i) {
            verifier.storeVerified("player" + i, UUID.randomUUID());
        }
        Field field = ProxyPremiumLoginVerifier.class.getDeclaredField("verified");
        field.setAccessible(true);
        assertEquals(256, ((Map<?, ?>) field.get(verifier)).size());
    }
}
