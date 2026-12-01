package fr.xephi.authme.service;

import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Tracks which players currently have an AuthMe-owned dialog open.
 * Used to ensure we only close dialogs that we opened, not dialogs from other plugins.
 *
 * <p>Records expire lazily: a player who disconnects before the normal quit cleanup runs cannot
 * leave a stale entry behind forever.</p>
 */
public class DialogStateService {

    private static final long TTL_NANOS = TimeUnit.MINUTES.toNanos(15);
    private static final long SWEEP_INTERVAL_NANOS = TimeUnit.MINUTES.toNanos(1);

    private final Map<UUID, Long> openDialogs = new ConcurrentHashMap<>();
    private final LongSupplier clock;
    private volatile long lastSweepNanos;

    @Inject
    public DialogStateService() {
        this(System::nanoTime);
    }

    DialogStateService(LongSupplier clock) {
        this.clock = clock;
        this.lastSweepNanos = clock.getAsLong() - SWEEP_INTERVAL_NANOS;
    }

    /**
     * Records that an AuthMe dialog was shown to the given player.
     *
     * @param player the player who was shown a dialog
     */
    public void markDialogOpen(Player player) {
        long now = clock.getAsLong();
        sweepExpired(now);
        openDialogs.put(player.getUniqueId(), now + TTL_NANOS);
    }

    /**
     * Removes the dialog-open record for the given player.
     * Returns {@code true} if the player had an AuthMe dialog tracked (and it was removed),
     * or {@code false} if there was no record (i.e. no AuthMe dialog was open for that player).
     *
     * @param player the player to clear
     * @return true if an AuthMe dialog was tracked for this player
     */
    public boolean clearDialogOpen(Player player) {
        Long expiresAt = openDialogs.remove(player.getUniqueId());
        return expiresAt != null && clock.getAsLong() <= expiresAt;
    }

    private void sweepExpired(long now) {
        if (now - lastSweepNanos < SWEEP_INTERVAL_NANOS) {
            return;
        }
        lastSweepNanos = now;
        openDialogs.entrySet().removeIf(entry -> now > entry.getValue());
    }
}
