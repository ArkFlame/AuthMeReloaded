package fr.xephi.authme.initialization;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SpawnLoader;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link OnShutdownPlayerSaver}.
 */
@ExtendWith({MockitoExtension.class, StartupTestExtension.class})
class OnShutdownPlayerSaverTest {

    @InjectMocks
    private OnShutdownPlayerSaver onShutdownPlayerSaver;

    @Mock
    private BukkitService bukkitService;
    @Mock
    private Settings settings;
    @Mock
    private ValidationService validationService;
    @Mock
    private DataSource dataSource;
    @Mock
    private SpawnLoader spawnLoader;
    @Mock
    private PlayerCache playerCache;
    @Mock
    private LimboService limboService;

    @BeforeEach
    void runScheduledWritesInline() {
        // Deterministic stand-in for the async scheduler: the latch must be released in every test.
        lenient().doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return mock(CancellableTask.class);
        }).when(bukkitService).runTaskAsynchronously(any(Runnable.class));
    }

    @Test
    void shouldSaveRemainingPlayersIfOneFails() {
        Player failing = mockPlayerInLimbo("Failing");
        Player other = mockPlayerInLimbo("Other");
        doReturn(Arrays.asList(failing, other)).when(bukkitService).getOnlinePlayers();
        doThrow(IllegalStateException.class).when(limboService).restoreData(failing);

        onShutdownPlayerSaver.saveAllPlayers();

        verify(playerCache).removePlayer("failing");
        verify(limboService).restoreData(other);
        verify(playerCache).removePlayer("other");
    }

    @Test
    void shouldRestoreRevokedOperatorOfPlayerWithoutLimbo() {
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");
        doReturn(Collections.singletonList(player)).when(bukkitService).getOnlinePlayers();
        given(settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(false);

        onShutdownPlayerSaver.saveAllPlayers();

        verify(limboService).restorePendingOperator(player);
        verify(playerCache).removePlayer("bobby");
    }

    @Test
    void shouldBatchQuitLocationWritesIntoOneAsyncTask() throws Exception {
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");
        doReturn(Collections.singletonList(player)).when(bukkitService).getOnlinePlayers();
        given(settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(true);
        World world = mock(World.class);
        given(world.getName()).willReturn("world");
        Location location = mock(Location.class);
        given(location.getX()).willReturn(12.5);
        given(location.getWorld()).willReturn(world);
        given(spawnLoader.getPlayerLocationOrSpawn(player)).willReturn(location);

        onShutdownPlayerSaver.saveAllPlayers();

        ArgumentCaptor<PlayerAuth> authCaptor = ArgumentCaptor.forClass(PlayerAuth.class);
        verify(dataSource).updateQuitLoc(authCaptor.capture());
        assertThat(authCaptor.getValue().getNickname(), equalTo("bobby"));
        assertThat(authCaptor.getValue().getQuitLocX(), equalTo(12.5));
        assertThat(authCaptor.getValue().getWorld(), equalTo("world"));
        verify(playerCache).removePlayer("bobby");
    }

    @Test
    void shouldNotPerformQuitLocationJdbcOnTheCallingThread() {
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");
        doReturn(Collections.singletonList(player)).when(bukkitService).getOnlinePlayers();
        given(settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(true);
        World world = mock(World.class);
        given(world.getName()).willReturn("world");
        Location location = mock(Location.class);
        given(location.getWorld()).willReturn(world);
        given(spawnLoader.getPlayerLocationOrSpawn(player)).willReturn(location);
        AtomicReference<Thread> writeThread = new AtomicReference<>();
        doAnswer(invocation -> {
            writeThread.set(Thread.currentThread());
            return true;
        }).when(dataSource).updateQuitLoc(any(PlayerAuth.class));

        onShutdownPlayerSaver.saveAllPlayers();

        assertNotSame(Thread.currentThread(), writeThread.get());
    }

    @Test
    void shouldSaveQuitLocationsEvenWhenPluginSchedulerIsDisabled() {
        // onDisable runs after Bukkit disabled the plugin: the plugin scheduler rejects every task.
        lenient().doThrow(new RejectedExecutionException("plugin disabled"))
            .when(bukkitService).runTaskAsynchronously(any(Runnable.class));
        Player bobby = mock(Player.class);
        given(bobby.getName()).willReturn("Bobby");
        Player other = mock(Player.class);
        given(other.getName()).willReturn("Other");
        doReturn(Arrays.asList(bobby, other)).when(bukkitService).getOnlinePlayers();
        given(settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(true);
        World world = mock(World.class);
        given(world.getName()).willReturn("world");
        Location location = mock(Location.class);
        given(location.getWorld()).willReturn(world);
        given(spawnLoader.getPlayerLocationOrSpawn(any(Player.class))).willReturn(location);
        AtomicReference<Thread> writeThread = new AtomicReference<>();
        doAnswer(invocation -> {
            writeThread.set(Thread.currentThread());
            return true;
        }).when(dataSource).updateQuitLoc(any(PlayerAuth.class));

        assertDoesNotThrow(onShutdownPlayerSaver::saveAllPlayers);

        // The shutdown saves must run on a dedicated thread, not on the (now rejecting) plugin scheduler.
        verify(dataSource, times(2)).updateQuitLoc(any(PlayerAuth.class));
        verify(bukkitService, never()).runTaskAsynchronously(any(Runnable.class));
        assertNotSame(Thread.currentThread(), writeThread.get());
    }

    private Player mockPlayerInLimbo(String name) {
        Player player = mock(Player.class);
        given(player.getName()).willReturn(name);
        given(limboService.hasLimboPlayer(player)).willReturn(true);
        return player;
    }
}
