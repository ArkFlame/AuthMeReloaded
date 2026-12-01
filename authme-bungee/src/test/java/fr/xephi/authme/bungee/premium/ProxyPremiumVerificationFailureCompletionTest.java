package fr.xephi.authme.bungee.premium;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Failure completion must drive the listener's failure branch and still resume the login. */
class ProxyPremiumVerificationFailureCompletionTest {

    @Test
    void shouldRunFailurePathAndResumeLoginWhenFutureFails() {
        List<String> failures = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        AtomicBoolean resumed = new AtomicBoolean();
        ProxyPremiumLoginVerifier verifier = new ProxyPremiumLoginVerifier("failure", message -> { });
        try {
            ProxyPremiumVerificationPacketListener listener = new ProxyPremiumVerificationPacketListener(
                name -> true, name -> false, failures::add, verifier, name -> false, warnings::add);

            listener.handleVerificationResult(
                CompletableFuture.failedFuture(new IllegalStateException("verifier stopped")),
                "alice", true, () -> resumed.set(true));

            assertTrue(resumed.get(), "a failed verification must still resume the login");
            assertEquals(List.of("alice"), failures);
            assertFalse(warnings.isEmpty());
        } finally {
            verifier.shutdown();
        }
    }
}
