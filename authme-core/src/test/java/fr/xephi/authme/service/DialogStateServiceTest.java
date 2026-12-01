package fr.xephi.authme.service;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link DialogStateService}. Time is injected so expiry needs no sleeping.
 */
class DialogStateServiceTest {

    private static final long TTL_NANOS = TimeUnit.MINUTES.toNanos(15);

    private final AtomicLong now = new AtomicLong();
    private final DialogStateService service = new DialogStateService(now::get);

    @Test
    void shouldTrackAndClearDialogForPlayer() {
        Player player = player(UUID.randomUUID());

        service.markDialogOpen(player);

        assertThat(service.clearDialogOpen(player), is(true));
        assertThat(service.clearDialogOpen(player), is(false));
    }

    @Test
    void shouldNotReportDialogWhoseRecordExpired() {
        Player player = player(UUID.randomUUID());
        service.markDialogOpen(player);

        now.set(TTL_NANOS + 1);

        assertThat(service.clearDialogOpen(player), is(false));
    }

    @Test
    void shouldSweepAbandonedRecordsOnNextMark() {
        Player abandoned = player(UUID.randomUUID());
        Player active = player(UUID.randomUUID());
        service.markDialogOpen(abandoned);
        now.set(TTL_NANOS + 1);

        service.markDialogOpen(active);

        assertThat(service.clearDialogOpen(abandoned), is(false));
        assertThat(service.clearDialogOpen(active), is(true));
    }

    private static Player player(UUID uuid) {
        Player player = mock(Player.class);
        given(player.getUniqueId()).willReturn(uuid);
        return player;
    }
}
