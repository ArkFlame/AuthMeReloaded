package fr.xephi.authme.bungee.premium;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression test for WS-134: shutdown must not orphan futures whose queued tasks are discarded. */
class ProxyPremiumLoginVerifierShutdownTest {

    @Test
    void shouldCompleteQueuedVerificationExceptionallyOnShutdown() throws Exception {
        ProxyPremiumLoginVerifier verifier = new ProxyPremiumLoginVerifier("shutdown", message -> { });
        ThreadPoolExecutor executor = (ThreadPoolExecutor) executor(verifier);
        CountDownLatch occupied = new CountDownLatch(4);
        CountDownLatch release = new CountDownLatch(1);
        for (int i = 0; i < 4; ++i) {
            executor.execute(() -> {
                occupied.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        assertTrue(occupied.await(2, TimeUnit.SECONDS), "verification threads did not start");
        try {
            verifier.startVerification("queued", "alice", UUID.randomUUID(), false);
            CompletableFuture<Optional<UUID>> future = verifier.completeVerification(
                verifier.claimPending("queued"), new byte[16], new byte[16]);
            assertFalse(future.isDone(), "verification task should still be queued");

            verifier.shutdown();

            assertTrue(future.isDone(), "shutdown must complete a discarded verification");
            assertTrue(future.isCompletedExceptionally());
            AtomicBoolean failureStageRan = new AtomicBoolean();
            AtomicBoolean resumed = new AtomicBoolean();
            future.handle((uuid, error) -> {
                failureStageRan.set(error != null);
                resumed.set(true);
                return null;
            }).join();
            assertTrue(failureStageRan.get(), "dependent failure branch must run");
            assertTrue(resumed.get(), "dependent stage must resume the login");
        } finally {
            release.countDown();
        }
    }

    private static ExecutorService executor(ProxyPremiumLoginVerifier verifier) throws Exception {
        Field field = ProxyPremiumLoginVerifier.class.getDeclaredField("verificationExecutor");
        field.setAccessible(true);
        return (ExecutorService) field.get(verifier);
    }
}
