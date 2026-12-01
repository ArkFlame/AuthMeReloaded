package fr.xephi.authme.service;

import fr.xephi.authme.platform.TeleportAdapter;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.InjectMocks;

import java.util.stream.Stream;

import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Tests that first-time players are spawned at the configured first spawn (issue #3094).
 */
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class TeleportationServiceFirstSpawnTest extends TeleportationServiceTestFixture {

    @InjectMocks
    private TeleportationService teleportationService;






    @Mock
    private TeleportAdapter teleportAdapter;

    @Test
    void shouldSendNewPlayerToFirstSpawnOnJoin() {
        // given
        givenSpawnSettings("authme,essentials,default");
        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        Location firstSpawn = new Location(mock(World.class), 10.0, 64.0, -20.0);
        given(spawnLoader.getFirstSpawn()).willReturn(firstSpawn);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportOnJoin(player);

        // then
        verify(teleportAdapter).teleportPlayer(player, firstSpawn);
    }

    @Test
    void shouldUsePreloadedStatusWithoutQueryingDatasource() {
        // given
        givenSpawnSettings("authme,essentials,default");
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Veteran");
        given(player.hasPlayedBefore()).willReturn(true);
        given(spawnLoader.getFirstSpawn()).willReturn(new Location(mock(World.class), 1.0, 2.0, 3.0));
        teleportationService.preloadAuthStatus("Veteran", true);

        // when
        teleportationService.teleportNewPlayerToFirstSpawn(player);

        // then: the returning player's status is answered from the preload, not the datasource
        verify(dataSource, never()).isAuthAvailableCached(any());
        verify(teleportAdapter, never()).teleportPlayer(any(), any());
    }

    @Test
    void shouldFallBackToDatasourceForUnknownPlayerWithoutPreload() {
        // given
        givenSpawnSettings("authme,essentials,default");
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Newbie");
        given(player.hasPlayedBefore()).willReturn(true);
        given(player.isOnline()).willReturn(true);
        Location firstSpawn = new Location(mock(World.class), 10.0, 64.0, -20.0);
        given(spawnLoader.getFirstSpawn()).willReturn(firstSpawn);
        given(dataSource.isAuthAvailableCached("Newbie")).willReturn(false);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportNewPlayerToFirstSpawn(player);

        // then
        verify(dataSource).isAuthAvailableCached("Newbie");
        verify(teleportAdapter).teleportPlayer(player, firstSpawn);
    }

    @Test
    void shouldUseFirstSpawnForNewPlayerInAsyncJoinHook() {
        // given
        givenSpawnSettings("authme,essentials,default");
        World world = mock(World.class);
        Location firstSpawn = new Location(world, 10.0, 64.0, -20.0);
        given(spawnLoader.getFirstSpawn()).willReturn(firstSpawn);

        // when
        Location result = teleportationService.prepareOnJoinSpawnLocation("Newbie", world);

        // then
        assertThat(result, equalTo(firstSpawn));
        verify(spawnLoader, never()).getSpawnLocation(any(World.class));
    }

    @ParameterizedTest(name = "priority \"{0}\" for {1}")
    @MethodSource("regularSpawnPriorities")
    void shouldKeepRegularSpawn(String spawnPriority, String playerName, boolean registered) {
        // given
        givenSpawnSettings(spawnPriority);
        World world = mock(World.class);
        Location regularSpawn = new Location(world, 1.0, 2.0, 3.0);
        given(dataSource.isAuthAvailableCached(playerName)).willReturn(registered);
        given(spawnLoader.getSpawnLocation(world)).willReturn(regularSpawn);

        // when
        Location result = teleportationService.prepareOnJoinSpawnLocation(playerName, world);

        // then
        assertThat(result, equalTo(regularSpawn));
        verify(spawnLoader, never()).getFirstSpawn();
    }

    private static Stream<Arguments> regularSpawnPriorities() {
        return Stream.of(
            Arguments.of("authme,essentials,default", "Veteran", true),
            Arguments.of("essentials,authme,default", "Newbie", false));
    }

    private void givenSpawnSettings(String spawnPriority) {
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(false);
        given(settings.getProperty(RestrictionSettings.SPAWN_PRIORITY)).willReturn(spawnPriority);
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(true);
    }
}
