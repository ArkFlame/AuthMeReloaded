package fr.xephi.authme.listener;

import fr.xephi.authme.service.TeleportationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static fr.xephi.authme.listener.SpawnLocationTestFixtures.spawnLocation;
import static fr.xephi.authme.listener.SpawnLocationTestFixtures.spawnLocationWithoutProfile;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
public class FoliaPlayerSpawnLocationListenerTest {
    @InjectMocks
    private FoliaPlayerSpawnLocationListener listener;
    @Mock
    private TeleportationService teleportationService;
    @Test
    public void shouldApplyCustomSpawnLocationFromFoliaAsyncEvent() {
        var spawn = spawnLocation("Bobby");
        given(teleportationService.prepareOnJoinSpawnLocation("Bobby", spawn.originalSpawn()))
            .willReturn(spawn.customSpawn());
        listener.onPlayerSpawn(spawn.event());
        verify(teleportationService).prepareOnJoinSpawnLocation("Bobby", spawn.originalSpawn());
        assertThat(spawn.event().getSpawnLocation(), is(spawn.customSpawn()));
    }

    @Test
    public void shouldLeaveDefaultSpawnWhenProfileHasNoName() {
        var spawn = spawnLocation(null);

        listener.onPlayerSpawn(spawn.event());

        verifyNoInteractions(teleportationService);
        assertThat(spawn.event().getSpawnLocation(), is(spawn.originalSpawn()));
    }

    @Test
    public void shouldLeaveDefaultSpawnWhenConnectionHasNoProfile() {
        var spawn = spawnLocationWithoutProfile();

        listener.onPlayerSpawn(spawn.event());

        verifyNoInteractions(teleportationService);
        assertThat(spawn.event().getSpawnLocation(), is(spawn.originalSpawn()));
    }
}
