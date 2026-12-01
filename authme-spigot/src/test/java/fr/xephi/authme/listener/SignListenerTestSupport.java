package fr.xephi.authme.listener;

import org.bukkit.event.Cancellable;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Shared cancellation contract for the two sign-open listener API variants. */
final class SignListenerTestSupport {
    private SignListenerTestSupport() {
    }

    static void assertCancelledOnlyWhen(boolean shouldCancel, Cancellable event) {
        if (shouldCancel) {
            verify(event).setCancelled(true);
        } else {
            verify(event, never()).setCancelled(anyBoolean());
        }
    }
}
