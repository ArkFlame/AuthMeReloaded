package fr.xephi.authme.task.purge;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.initialization.StartupTestExtension;
import fr.xephi.authme.permission.PermissionNode;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.permission.PlayerStatePermission;
import fr.xephi.authme.service.CancellableTask;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.google.common.collect.Sets.newHashSet;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.hamcrest.MockitoHamcrest.argThat;

/**
 * Test for {@link PurgeTask}.
 */
@ExtendWith({MockitoExtension.class, StartupTestExtension.class})
class PurgeTaskTest {

    private static final PermissionNode BYPASS_NODE = PlayerStatePermission.BYPASS_PURGE;

    private Map<OfflinePlayer, Boolean> playerBypassAssignments = new HashMap<>();
    private Object previousServer;

    @Mock
    private PermissionsManager permissionsManager;

    @Mock
    private PurgeService purgeService;

    @Captor
    private ArgumentCaptor<Collection<OfflinePlayer>> playerCaptor;

    @Captor
    private ArgumentCaptor<Collection<String>> namesCaptor;

    @BeforeEach
    void snapshotBukkitServer() {
        previousServer = ReflectionTestUtils.getFieldValue(Bukkit.class, null, "server");
    }

    @AfterEach
    void resetBukkitServer() {
        ReflectionTestUtils.setField(Bukkit.class, null, "server", previousServer);
    }

    @Test
    void shouldRunTask() {
        Set<String> names =
            newHashSet("alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel", "india");
        // alpha and echo have bypass permission
        // Foxtrot and india are not present as OfflinePlayer
        // Additionally, BOGUS and 123456 are not present in the names list
        OfflinePlayer[] players = new OfflinePlayer[]{
            mockOfflinePlayer("Alpha", true),  mockOfflinePlayer("BOGUS", false),  mockOfflinePlayer("charlie", false),
            mockOfflinePlayer("Delta", false), mockOfflinePlayer("BRAVO", false),  mockOfflinePlayer("Echo", true),
            mockOfflinePlayer("Golf", false),  mockOfflinePlayer("123456", false), mockOfflinePlayer("HOTEL", false)};
        setPermissionsBehavior();
        PurgeTask task = new PurgeTask(purgeService, permissionsManager, null, names, players);

        // when (1 - first run, 5 players per run)
        task.run();

        // then (1)
        // In the first run, Alpha to BRAVO (see players list above) went through. One of those players is not present
        // in the names list, so expect the permission manager to have been called four times
        verify(permissionsManager, times(4)).hasPermissionOffline(any(OfflinePlayer.class), eq(BYPASS_NODE));
        // Alpha has the bypass permission, so we expect charlie, Delta and BRAVO to be purged
        assertRanPurgeWithPlayers(players[2], players[3], players[4]);

        // when (2)
        reset(purgeService, permissionsManager);
        setPermissionsBehavior();
        task.run();

        // then (2)
        // Echo, Golf, HOTEL
        verify(permissionsManager, times(3)).hasPermissionOffline(any(OfflinePlayer.class), eq(BYPASS_NODE));
        assertRanPurgeWithPlayers(players[6], players[8]);

        // given (3)
        // Third round: no more OfflinePlayer objects, but some names remain
        reset(purgeService, permissionsManager);
        given(permissionsManager.hasPermissionOffline("india", BYPASS_NODE)).willReturn(true);
        given(permissionsManager.hasPermissionOffline("foxtrot", BYPASS_NODE)).willReturn(false);

        // when (3)
        task.run();

        // then (3)
        // We no longer have any OfflinePlayers, so lookup of permissions was done with the names
        verify(permissionsManager, times(2)).hasPermissionOffline(anyString(), eq(BYPASS_NODE));
        verify(permissionsManager, never()).hasPermissionOffline(any(OfflinePlayer.class), any(PermissionNode.class));
        assertRanPurgeWithNames("foxtrot");
    }

    /**
     * #1008: OfflinePlayer#getName may return null.
     */
    @Test
    void shouldHandleOfflinePlayerWithNullName() {
        Set<String> names = newHashSet("name1", "name2");
        OfflinePlayer[] players = new OfflinePlayer[]{
            mockOfflinePlayer(null, false),  mockOfflinePlayer("charlie", false),  mockOfflinePlayer("name1", false)};
        setPermissionsBehavior();

        PurgeTask task = new PurgeTask(purgeService, permissionsManager, null, names, players);

        task.run();

        assertRanPurgeWithPlayers(players[2]);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldStopTaskAndInformSenderUponCompletion(boolean usePlayer) {
        Set<String> names = newHashSet("name1", "name2");
        Server server = mock(Server.class);
        ReflectionTestUtils.setField(Bukkit.class, null, "server", server);
        CommandSender expectedSender;
        PurgeTask task;
        if (usePlayer) {
            Player sender = mock(Player.class);
            UUID uuid = UUID.randomUUID();
            given(sender.getUniqueId()).willReturn(uuid);
            given(server.getPlayer(uuid)).willReturn(sender);
            task = new PurgeTask(purgeService, permissionsManager, sender, names, new OfflinePlayer[0]);
            expectedSender = sender;
        } else {
            ConsoleCommandSender console = mock(ConsoleCommandSender.class);
            given(server.getConsoleSender()).willReturn(console);
            task = new PurgeTask(purgeService, permissionsManager, null, names, new OfflinePlayer[0]);
            expectedSender = console;
        }
        CancellableTask taskHandle = mock(CancellableTask.class);
        task.setTaskHandle(taskHandle);

        task.run(); // Run for the first time -> results in empty names list
        task.run();

        verify(taskHandle).cancel();
        verify(expectedSender).sendMessage(argThat(containsString("Database has been purged successfully")));
    }

    /**
     * An empty portion does not mean all offline players were seen: a name-only lookup at that
     * point would skip the bypass check of players in later portions.
     */
    @Test
    void shouldNotSwitchToNameLookupBeforeAllOfflinePlayersWereChecked() {
        Set<String> names = newHashSet("charlie", "delta");
        OfflinePlayer[] players = new OfflinePlayer[7];
        for (int i = 0; i < 5; i++) {
            players[i] = mockOfflinePlayer("other" + i, false);
        }
        players[5] = mockOfflinePlayer("Charlie", false);
        players[6] = mockOfflinePlayer("Delta", true);
        PurgeTask task = new PurgeTask(purgeService, permissionsManager, null, names, players);

        task.run();

        verify(purgeService).executePurge(playerCaptor.capture(), namesCaptor.capture());
        assertThat(playerCaptor.getValue(), empty());
        assertThat(namesCaptor.getValue(), empty());
        verify(permissionsManager, never()).hasPermissionOffline(anyString(), eq(BYPASS_NODE));

        reset(purgeService, permissionsManager);
        setPermissionsBehavior();
        task.run();

        verify(purgeService).executePurge(playerCaptor.capture(), namesCaptor.capture());
        assertThat(playerCaptor.getValue(), containsInAnyOrder(players[5]));
        assertThat(namesCaptor.getValue(), containsInAnyOrder("Charlie"));
        verify(permissionsManager, never()).hasPermissionOffline(anyString(), eq(BYPASS_NODE));
    }

    @Test
    void shouldStopPurgeWhenPluginIsDisabled() {
        Server server = mock(Server.class);
        PluginManager pluginManager = mock(PluginManager.class);
        Plugin plugin = mock(Plugin.class);
        given(server.getPluginManager()).willReturn(pluginManager);
        given(pluginManager.getPlugin("AuthMe")).willReturn(plugin);
        given(plugin.isEnabled()).willReturn(false);
        ReflectionTestUtils.setField(Bukkit.class, null, "server", server);
        CancellableTask taskHandle = mock(CancellableTask.class);
        PurgeTask task = new PurgeTask(purgeService, permissionsManager, null, newHashSet("alpha"),
            new OfflinePlayer[0]);
        task.setTaskHandle(taskHandle);

        task.run();

        verify(purgeService, never()).executePurge(anyCollection(), anyCollection());
        verify(purgeService).setPurging(false);
        verify(taskHandle).cancel();
    }

    private OfflinePlayer mockOfflinePlayer(String name, boolean hasBypassPermission) {
        OfflinePlayer player = mock(OfflinePlayer.class);
        given(player.getName()).willReturn(name);
        playerBypassAssignments.put(player, hasBypassPermission);
        return player;
    }

    private void setPermissionsBehavior() {
        given(permissionsManager.hasPermissionOffline(any(OfflinePlayer.class), eq(BYPASS_NODE)))
            .willAnswer((Answer<Boolean>) invocationOnMock -> {
                OfflinePlayer player = invocationOnMock.getArgument(0);
                Boolean hasPermission = playerBypassAssignments.get(player);
                if (hasPermission == null) {
                    throw new IllegalStateException("Unexpected check of '" + BYPASS_NODE
                        + "' with player = " + player);
                }
                return hasPermission;
            });
        given(permissionsManager.loadUserData(any(OfflinePlayer.class))).willReturn(true);
    }

    private void assertRanPurgeWithPlayers(OfflinePlayer... players) {
        String[] names = Arrays.stream(players).map(OfflinePlayer::getName).toArray(String[]::new);
        verify(purgeService).executePurge(playerCaptor.capture(), namesCaptor.capture());
        assertThat(namesCaptor.getValue(), containsInAnyOrder(names));
        assertThat(playerCaptor.getValue(), containsInAnyOrder(players));
    }

    private void assertRanPurgeWithNames(String... names) {
        verify(purgeService).executePurge(playerCaptor.capture(), namesCaptor.capture());
        assertThat(namesCaptor.getValue(), containsInAnyOrder(names));
        assertThat(playerCaptor.getValue(), empty());
    }

}
