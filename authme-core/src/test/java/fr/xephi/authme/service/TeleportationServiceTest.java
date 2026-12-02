package fr.xephi.authme.service;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.limbo.LimboPlayer;
import fr.xephi.authme.events.FirstSpawnTeleportEvent;
import fr.xephi.authme.events.SpawnTeleportEvent;
import fr.xephi.authme.platform.PlatformAdapter;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.InjectMocks;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link TeleportationService}.
 */
class TeleportationServiceTest extends TeleportationServiceTestFixture {

    @InjectMocks
    private TeleportationService teleportationService;






    @Mock
    private PlatformAdapter platformAdapter;

    @BeforeEach
    void setUpForcedWorlds() {
        given(settings.getProperty(RestrictionSettings.FORCE_SPAWN_ON_WORLDS))
            .willReturn(Arrays.asList("forced1", "OtherForced"));
        teleportationService.reload();

        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(false);
    }

    // -----------
    // JOINING
    // -----------
    @Test
    void shouldNotTeleportPlayerOnJoin() {
        // given
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(true);
        Player player = mock(Player.class);

        // when
        teleportationService.teleportOnJoin(player);

        // then
        verifyNoInteractions(player);
        verifyNoInteractions(bukkitService);
    }

    @Test
    void shouldTeleportPlayerToFirstSpawn() {
        // given
        Player player = mock(Player.class);
        given(player.hasPlayedBefore()).willReturn(false);
        given(player.isOnline()).willReturn(true);
        Location firstSpawn = mockLocation();
        given(spawnLoader.getFirstSpawn()).willReturn(firstSpawn);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportNewPlayerToFirstSpawn(player);

        // then
        verify(platformAdapter).teleportPlayer(player, firstSpawn);
        verify(bukkitService).callEvent(any(FirstSpawnTeleportEvent.class));
        verify(spawnLoader).getFirstSpawn();
        verify(spawnLoader, never()).getSpawnLocation(any(Player.class));
    }

    @Test
    void shouldTeleportPlayerToSpawn() {
        // given
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(true);
        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        Location spawn = mockLocation();
        given(spawnLoader.getSpawnLocation(player)).willReturn(spawn);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportOnJoin(player);

        // then
        verify(platformAdapter).teleportPlayer(player, spawn);
        verify(bukkitService).callEvent(any(SpawnTeleportEvent.class));
        verify(spawnLoader).getSpawnLocation(player);
    }

    @Test
    // No first spawn defined, no teleport settings enabled
    void shouldNotTeleportNewPlayer() {
        // given
        Player player = mock(Player.class);
        given(spawnLoader.getFirstSpawn()).willReturn(null);

        // when
        teleportationService.teleportNewPlayerToFirstSpawn(player);

        // then
        verify(platformAdapter, never()).teleportPlayer(eq(player), any(Location.class));
        verify(spawnLoader).getFirstSpawn();
        verify(spawnLoader, never()).getSpawnLocation(any(Player.class));
        verifyNoInteractions(bukkitService);
    }

    @ParameterizedTest(name = "NO_TELEPORT={0}")
    @ValueSource(booleans = {true, false})
    void shouldNotTeleportPlayerToFirstSpawn(boolean noTeleport) {
        // given
        Player player = mock(Player.class);
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(noTeleport);

        // when
        teleportationService.teleportNewPlayerToFirstSpawn(player);

        // then
        verify(platformAdapter, never()).teleportPlayer(eq(player), any(Location.class));
        verifyNoInteractions(bukkitService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("vetoedSpawnEvents")
    void shouldNotTeleportPlayerForVetoedEvent(String description, Consumer<SpawnTeleportEvent> veto) {
        // given
        final Player player = mock(Player.class);
        Location spawn = mockLocation();
        given(spawnLoader.getSpawnLocation(player)).willReturn(spawn);
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(true);
        doAnswer(invocation -> {
            SpawnTeleportEvent event = (SpawnTeleportEvent) invocation.getArguments()[0];
            assertThat(event.getPlayer(), equalTo(player));
            veto.accept(event);
            return null;
        }).when(bukkitService).callEvent(any(SpawnTeleportEvent.class));
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportOnJoin(player);

        // then
        verify(bukkitService).callEvent(any(SpawnTeleportEvent.class));
        verify(platformAdapter, never()).teleportPlayer(eq(player), any(Location.class));
    }

    private static Stream<Arguments> vetoedSpawnEvents() {
        return Stream.of(
            Arguments.of("removed location", (Consumer<SpawnTeleportEvent>) event -> event.setTo(null)),
            Arguments.of("cancelled", (Consumer<SpawnTeleportEvent>) event -> event.setCancelled(true)));
    }

    @Test
    public void shouldNotTeleportUnregisteredPlayerOnJoinIfRegistrationOptional() {
        // given
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(false);
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");
        given(dataSource.isAuthAvailableCached("Bobby")).willReturn(false);

        // when
        teleportationService.teleportOnJoin(player);

        // then
        verifyNoInteractions(bukkitService, spawnLoader);
        verify(platformAdapter, never()).teleportPlayer(eq(player), any(Location.class));
    }

    @Test
    public void shouldNotTeleportUnregisteredPlayerViaPrepareOnJoinIfRegistrationOptional() {
        // given
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(false);
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");
        given(dataSource.isAuthAvailableCached("Bobby")).willReturn(false);

        // when
        Location result = teleportationService.prepareOnJoinSpawnLocation(player);

        // then
        assertThat(result, equalTo(null));
    }

    @Test
    void shouldPrepareCustomSpawnLocationWithoutPlayerInstance() {
        // given
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(true);
        World world = mock(World.class);
        Location spawn = mockLocation();
        given(spawnLoader.getSpawnLocation(world)).willReturn(spawn);

        // when
        Location result = teleportationService.prepareOnJoinSpawnLocation("Bobby", world);

        // then
        assertThat(result, equalTo(spawn));
        verify(spawnLoader).getSpawnLocation(world);
        verifyNoInteractions(bukkitService);
    }

    @Test
    void shouldRememberOriginalJoinLocationForAsyncJoinEvent() {
        // given
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(true);
        World world = mock(World.class);
        Location originalSpawn = new Location(world, 1.0, 64.0, 1.0);
        Location spawn = mockLocation();
        given(spawnLoader.getSpawnLocation(world)).willReturn(spawn);

        // when
        Location result = teleportationService.prepareOnJoinSpawnLocation("Bobby", originalSpawn);

        // then
        assertThat(result, equalTo(spawn));
        assertThat(teleportationService.consumeOriginalJoinLocation("Bobby", null), equalTo(originalSpawn));
    }

    @Test
    void shouldBoundRememberedJoinLocations() {
        // given / when - players who disconnect before the join is finalized must not pile up entries
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(false);
        teleportationService.reload();
        assertThat(teleportationService.prepareOnJoinSpawnLocation("player0", (World) null), equalTo(null));
        World world = mock(World.class);
        for (int i = 0; i < 1040; ++i) {
            teleportationService.rememberOriginalJoinLocation("player" + i, new Location(world, i, 64, 0));
        }

        // then
        int remaining = 0;
        for (int i = 0; i < 1040; ++i) {
            if (teleportationService.peekOriginalJoinLocation("player" + i) != null) {
                ++remaining;
            }
        }
        assertThat(remaining, equalTo(1024));
    }

    @Test
    void shouldBoundPreloadedAuthStatusWithoutDroppingAllEntries() {
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(false);
        // Read the settings stubbed in setUp so strict stubbing stays satisfied
        assertThat(teleportationService.prepareOnJoinSpawnLocation("player0", (World) null), equalTo(null));
        for (int i = 0; i < 1040; ++i) {
            teleportationService.preloadAuthStatus("player" + i, i % 2 == 0);
        }

        Map<String, Boolean> cached = ReflectionTestUtils.getFieldValue(
            TeleportationService.class, teleportationService, "preloadedAuthStatus");
        assertThat(cached.size(), equalTo(1024));
        int surviving = 0;
        for (int i = 0; i < 1040; ++i) {
            if (cached.containsKey("player" + i)) {
                ++surviving;
            }
        }
        // A single-entry eviction keeps the useful entries; clearing the map would discard nearly all of them
        assertThat(surviving, equalTo(1024));
    }

    @Test
    void shouldEvictOldestPreloadedStatusAndKeepNewest() {
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(false);
        assertThat(teleportationService.prepareOnJoinSpawnLocation("player0", (World) null), equalTo(null));
        for (int i = 0; i < 1024; ++i) {
            teleportationService.preloadAuthStatus("player" + i, true);
        }

        teleportationService.preloadAuthStatus("newest", true);

        Map<String, Boolean> cached = ReflectionTestUtils.getFieldValue(
            TeleportationService.class, teleportationService, "preloadedAuthStatus");
        assertThat(cached.size(), equalTo(1024));
        assertThat(cached.containsKey("newest"), equalTo(true));
        assertThat(cached.containsKey("player0"), equalTo(false));
        assertThat(cached.containsKey("player1023"), equalTo(true));
    }

    @Test
    void shouldEvictOldestJoinLocationAndKeepNewest() {
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(false);
        teleportationService.reload();
        assertThat(teleportationService.prepareOnJoinSpawnLocation("player0", (World) null), equalTo(null));
        World world = mock(World.class);
        for (int i = 0; i < 1024; ++i) {
            teleportationService.rememberOriginalJoinLocation("player" + i, new Location(world, i, 64, 0));
        }

        teleportationService.rememberOriginalJoinLocation("newest", new Location(world, 9, 64, 9));

        assertThat(teleportationService.peekOriginalJoinLocation("newest") != null, equalTo(true));
        assertThat(teleportationService.peekOriginalJoinLocation("player0") == null, equalTo(true));
        assertThat(teleportationService.peekOriginalJoinLocation("player1023") != null, equalTo(true));
    }

    @Test
    void shouldUseModifiedSpawnLocationFromJoinEvent() {
        // given
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(true);
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");
        Location originalSpawn = mockLocation();
        Location modifiedSpawn = mockLocation();
        given(spawnLoader.getSpawnLocation(player)).willReturn(originalSpawn);
        doAnswer(invocation -> {
            SpawnTeleportEvent event = invocation.getArgument(0);
            event.setTo(modifiedSpawn);
            return null;
        }).when(bukkitService).callEvent(any(SpawnTeleportEvent.class));

        // when
        Location result = teleportationService.prepareOnJoinSpawnLocation(player);

        // then
        assertThat(result, equalTo(modifiedSpawn));
    }

    // ---------
    // LOGIN
    // ---------
    @Test
    void shouldNotTeleportUponLogin() {
        // given
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(true);
        Player player = mock(Player.class);
        PlayerAuth auth = mock(PlayerAuth.class);
        LimboPlayer limbo = mock(LimboPlayer.class);

        // when
        teleportationService.teleportOnLogin(player, auth, limbo);

        // then
        verifyNoInteractions(player, auth, limbo, bukkitService, spawnLoader);
    }

    @Test
    void shouldTeleportPlayerToSpawnAfterLogin() {
        // given
        given(settings.getProperty(RestrictionSettings.FORCE_SPAWN_LOCATION_AFTER_LOGIN)).willReturn(true);
        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        Location spawn = mockLocation();
        given(spawnLoader.getSpawnLocation(player)).willReturn(spawn);
        PlayerAuth auth = mock(PlayerAuth.class);
        LimboPlayer limbo = mock(LimboPlayer.class);
        Location limboLocation = mockLocation();
        given(limboLocation.getWorld().getName()).willReturn("forced1");
        given(limbo.getLocation()).willReturn(limboLocation);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportOnLogin(player, auth, limbo);

        // then
        verify(platformAdapter).teleportPlayer(player, spawn);
    }

    @Test
    void shouldUseStoredQuitWorldForForceSpawnAfterLogin() {
        // given: the limbo location was moved to a non-forced world, but the stored quit world is forced
        given(settings.getProperty(RestrictionSettings.FORCE_SPAWN_LOCATION_AFTER_LOGIN)).willReturn(true);
        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        Location spawn = mockLocation();
        given(spawnLoader.getSpawnLocation(player)).willReturn(spawn);
        PlayerAuth auth = mock(PlayerAuth.class);
        given(auth.getWorld()).willReturn("forced1");
        LimboPlayer limbo = mock(LimboPlayer.class);
        Location limboLocation = mockLocation();
        given(limboLocation.getWorld().getName()).willReturn("spawnWorld");
        given(limbo.getLocation()).willReturn(limboLocation);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportOnLogin(player, auth, limbo);

        // then
        verify(platformAdapter).teleportPlayer(player, spawn);
    }

    // Check that the worlds for "force spawn loc after login" are case-sensitive
    @Test
    void shouldNotTeleportToSpawnForOtherCaseInWorld() {
        // given
        given(settings.getProperty(RestrictionSettings.FORCE_SPAWN_LOCATION_AFTER_LOGIN)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(false);
        Player player = mock(Player.class);
        Location spawn = mockLocation();
        PlayerAuth auth = mock(PlayerAuth.class);
        LimboPlayer limbo = mock(LimboPlayer.class);
        Location limboLocation = mockLocation();
        given(limboLocation.getWorld().getName()).willReturn("Forced1"); // different case
        given(limbo.getLocation()).willReturn(limboLocation);

        // when
        teleportationService.teleportOnLogin(player, auth, limbo);

        // then
        verify(platformAdapter, never()).teleportPlayer(eq(player), eq(spawn));
        verifyNoInteractions(bukkitService, spawnLoader);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldTeleportToPlayerAuthLocation(boolean worldFound) {
        // given
        given(settings.getProperty(RestrictionSettings.FORCE_SPAWN_LOCATION_AFTER_LOGIN)).willReturn(false);
        PlayerAuth auth = createAuthWithQuitLocation();
        World world = mock(World.class);
        given(bukkitService.getWorld("myWorld")).willReturn(worldFound ? world : null);

        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        if (!worldFound) {
            given(player.getWorld()).willReturn(world);
        }
        LimboPlayer limbo = mock(LimboPlayer.class);
        Location limboLocation = mockLocation();
        given(limbo.getLocation()).willReturn(limboLocation);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportOnLogin(player, auth, limbo);

        // then
        ArgumentCaptor<Location> locationCaptor = ArgumentCaptor.forClass(Location.class);
        verify(platformAdapter).teleportPlayer(eq(player), locationCaptor.capture());
        assertCorrectLocation(locationCaptor.getValue(), auth, world);
    }

    @Test
    void shouldNotTeleportIfPlayerIsAlreadyAtQuitLocation() {
        // given
        given(settings.getProperty(RestrictionSettings.FORCE_SPAWN_LOCATION_AFTER_LOGIN)).willReturn(false);
        PlayerAuth auth = createAuthWithQuitLocation();
        World world = mock(World.class);
        given(bukkitService.getWorld("myWorld")).willReturn(world);

        Player player = mock(Player.class);
        given(player.getLocation()).willReturn(new Location(world, auth.getQuitLocX(), auth.getQuitLocY(),
            auth.getQuitLocZ(), 90.0f, 45.0f));

        // when
        teleportationService.teleportOnLogin(player, auth, null);

        // then
        verify(bukkitService).getWorld("myWorld");
        verify(player).getLocation();
        verifyNoInteractions(platformAdapter, spawnLoader);
    }

    @Test
    void shouldUseRememberedJoinLocationIfQuitLocationIsStillAtSchemaDefaults() {
        // given
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(true);

        PlayerAuth auth = PlayerAuth.builder()
            .name("bobby")
            .build();
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");
        given(player.isOnline()).willReturn(true);
        World world = mock(World.class);
        Location rememberedJoinLocation = new Location(world, 12.0, 70.0, -8.0);
        teleportationService.rememberOriginalJoinLocation("Bobby", rememberedJoinLocation);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportOnLogin(player, auth, null);

        // then
        ArgumentCaptor<Location> locationCaptor = ArgumentCaptor.forClass(Location.class);
        verify(platformAdapter).teleportPlayer(eq(player), locationCaptor.capture());
        assertThat(locationCaptor.getValue(), equalTo(rememberedJoinLocation));
        verifyNoInteractions(spawnLoader);
    }

    @Test
    void shouldUseLimboLocationIfQuitLocationIsStillAtSchemaDefaults() {
        // given
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(true);

        PlayerAuth auth = PlayerAuth.builder()
            .name("bobby")
            .build();
        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        LimboPlayer limbo = mock(LimboPlayer.class);
        Location limboLocation = mockLocation();
        given(limbo.getLocation()).willReturn(limboLocation);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportOnLogin(player, auth, limbo);

        // then
        verify(platformAdapter).teleportPlayer(player, limboLocation);
        verifyNoInteractions(spawnLoader);
    }

    @Test
    void shouldTeleportWithLimboPlayerIfSaveQuitLocIsDisabled() {
        // given
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(false);
        given(settings.getProperty(RestrictionSettings.FORCE_SPAWN_LOCATION_AFTER_LOGIN)).willReturn(false);

        PlayerAuth auth = createAuthWithLocation();
        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        LimboPlayer limbo = mock(LimboPlayer.class);
        Location location = mockLocation();
        given(limbo.getLocation()).willReturn(location);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        teleportationService.teleportOnLogin(player, auth, limbo);

        // then
        verify(platformAdapter).teleportPlayer(player, location);
    }

    @Test
    void shouldNotTeleportForNullLocationInLimboPlayer() {
        // given
        given(settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(false);
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);

        PlayerAuth auth = PlayerAuth.builder().name("bobby").build();
        Player player = mock(Player.class);
        LimboPlayer limbo = mock(LimboPlayer.class);

        // when
        teleportationService.teleportOnLogin(player, auth, limbo);

        // then
        verifyNoInteractions(platformAdapter);
        verify(limbo).getLocation();
    }

    private static void assertCorrectLocation(Location location, PlayerAuth auth, World world) {
        assertThat(location.getX(), equalTo(auth.getQuitLocX()));
        assertThat(location.getY(), equalTo(auth.getQuitLocY()));
        assertThat(location.getZ(), equalTo(auth.getQuitLocZ()));
        assertThat(location.getWorld(), equalTo(world));
    }

    // We check that the World in Location is set, this method creates a mock World in Location for us
    private static Location mockLocation() {
        return new Location(mock(World.class), 0.0, 0.0, 0.0);
    }

    private PlayerAuth createAuthWithQuitLocation() {
        given(settings.getProperty(RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(true);
        PlayerAuth auth = createAuthWithLocation();
        auth.setWorld("myWorld");
        return auth;
    }

    private static PlayerAuth createAuthWithLocation() {
        return PlayerAuth.builder()
            .name("bobby")
            .locX(123.45).locY(23.4).locZ(-4.567)
            .build();
    }
}
