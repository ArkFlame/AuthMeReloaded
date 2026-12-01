package fr.xephi.authme.listener;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import org.bukkit.Location;
import org.bukkit.World;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** Shared mock setup for the Paper and Folia async spawn-location listener tests. */
final class SpawnLocationTestFixtures {
    private SpawnLocationTestFixtures() {
    }

    static SpawnLocation spawnLocation(String playerName) {
        World world = mock(World.class);
        Location originalSpawn = new Location(world, 1.0, 64.0, 1.0);
        Location customSpawn = new Location(world, 10.0, 70.0, 10.0);
        PlayerProfile profile = mock(PlayerProfile.class);
        given(profile.getName()).willReturn(playerName);
        PlayerConfigurationConnection connection = mock(PlayerConfigurationConnection.class);
        given(connection.getProfile()).willReturn(profile);
        return new SpawnLocation(originalSpawn, customSpawn,
            new AsyncPlayerSpawnLocationEvent(connection, originalSpawn, false));
    }

    /** Connection whose profile is gone, as can happen during shutdown or reload. */
    static SpawnLocation spawnLocationWithoutProfile() {
        World world = mock(World.class);
        Location originalSpawn = new Location(world, 1.0, 64.0, 1.0);
        Location customSpawn = new Location(world, 10.0, 70.0, 10.0);
        PlayerConfigurationConnection connection = mock(PlayerConfigurationConnection.class);
        return new SpawnLocation(originalSpawn, customSpawn,
            new AsyncPlayerSpawnLocationEvent(connection, originalSpawn, false));
    }

    record SpawnLocation(Location originalSpawn, Location customSpawn, AsyncPlayerSpawnLocationEvent event) {
    }
}
