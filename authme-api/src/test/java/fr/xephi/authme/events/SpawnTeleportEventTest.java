package fr.xephi.authme.events;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.sameInstance;

/** Focused checks for the spawn teleport variants and their inherited teleport state. */
class SpawnTeleportEventTest {

    private final Location from = EventTestFixtures.location();
    private final Location to = EventTestFixtures.location();
    private final Player player = EventTestFixtures.playerAt(from);

    @Test
    void firstSpawnEventExposesTeleportState() {
        FirstSpawnTeleportEvent event = new FirstSpawnTeleportEvent(player, to);

        assertThat(event.getPlayer(), sameInstance(player));
        assertThat(event.getFrom(), sameInstance(from));
        assertThat(event.getTo(), sameInstance(to));
        assertThat(event.isAsynchronous(), equalTo(false));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void spawnEventExposesAuthenticationFlag(boolean authenticated) {
        SpawnTeleportEvent event = new SpawnTeleportEvent(player, to, authenticated);
        assertThat(event.isAuthenticated(), equalTo(authenticated));
        assertThat(event.getPlayer(), sameInstance(player));
        assertThat(event.getFrom(), sameInstance(from));
        assertThat(event.getTo(), sameInstance(to));
        assertThat(event.isAsynchronous(), equalTo(false));
    }

    @Test
    void destinationRemainsMutable() {
        SpawnTeleportEvent event = new SpawnTeleportEvent(player, to, false);
        Location replacement = EventTestFixtures.location();
        event.setTo(replacement);
        assertThat(event.getTo(), sameInstance(replacement));
        assertThat(event.getFrom(), sameInstance(from));
    }
}
