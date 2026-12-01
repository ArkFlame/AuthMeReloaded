package fr.xephi.authme.data.limbo.persistence;

import org.bukkit.entity.Player;

import java.util.UUID;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Shared fixtures for the limbo persistence tests.
 */
final class PersistenceTestFixtures {

    private PersistenceTestFixtures() {
    }

    static Player mockPlayer(UUID uuid) {
        Player player = mock(Player.class);
        given(player.getUniqueId()).willReturn(uuid);
        return player;
    }
}
