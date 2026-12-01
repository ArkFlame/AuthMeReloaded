package fr.xephi.authme.events;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;

/** Verifies the origin/destination contract shared by all teleport events. */
class TeleportEventContractTest {

    private final Location from = EventTestFixtures.location();
    private final Location to = EventTestFixtures.location();
    private final Player player = EventTestFixtures.playerAt(from);

    @Test
    void shouldExposeImmutableOriginAndMutableDestination() {
        AuthMeTeleportEvent event = new AuthMeTeleportEvent(player, to);

        assertThat(event.getPlayer(), sameInstance(player));
        assertThat(event.getFrom(), sameInstance(from));
        assertThat(event.getTo(), sameInstance(to));
        assertThat(event.isAsynchronous(), equalTo(false));

        Location replacement = EventTestFixtures.location();
        event.setTo(replacement);
        assertThat(event.getTo(), sameInstance(replacement));
        assertThat(event.getFrom(), sameInstance(from));

        event.setTo(null);
        assertThat(event.getTo(), nullValue());
    }

    @Test
    void shouldInheritCancellation() {
        AuthMeTeleportEvent event = new AuthMeTeleportEvent(player, to);

        assertThat(event.isCancelled(), equalTo(false));
        event.setCancelled(true);
        assertThat(event.isCancelled(), equalTo(true));
    }
}
