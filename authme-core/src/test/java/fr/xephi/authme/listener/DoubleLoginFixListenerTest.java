package fr.xephi.authme.listener;

import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.settings.properties.SecuritySettings;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.withSettings;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static fr.xephi.authme.listener.TestPlayerUtils.mockInline;

/**
 * Test for {@link DoubleLoginFixListener}.
 */
@ExtendWith(MockitoExtension.class)
class DoubleLoginFixListenerTest {

    @InjectMocks
    private DoubleLoginFixListener listener;

    @Mock(mockMaker = MockMakers.INLINE)
    private CommonService commonService;

    @Mock
    private BukkitService bukkitService;

    @Test
    void shouldNotKickAnyoneWhenFeatureIsDisabled() {
        given(commonService.getProperty(SecuritySettings.ANTI_GHOST_PLAYERS)).willReturn(false);

        withBukkitServer(mockInline(Server.class),
            () -> listener.onDuplicateNameJoin(mockInline(PlayerJoinEvent.class)));

        verify(commonService).getProperty(SecuritySettings.ANTI_GHOST_PLAYERS);
        verify(commonService, never()).retrieveSingleMessage(any(), any(MessageKey.class));
    }

    @Test
    void shouldKickDuplicateNameIgnoringCase() {
        given(commonService.getProperty(SecuritySettings.ANTI_GHOST_PLAYERS)).willReturn(true);
        Player first = mockPlayerWithName("Ghost");
        Player duplicate = mockPlayerWithName("ghost");
        given(commonService.retrieveSingleMessage(duplicate, MessageKey.DOUBLE_LOGIN_FIX))
            .willReturn("Doubled login");
        willAnswer(inv -> {
            ((Runnable) inv.getArgument(1)).run();
            return null;
        }).given(bukkitService).scheduleSyncTaskFromOptionallyAsyncTask(eq(duplicate), any(Runnable.class));

        withBukkitServer(serverWithPlayers(first, duplicate),
            () -> listener.onDuplicateNameJoin(joinEventFor(duplicate)));

        verify(first, never()).kickPlayer("Doubled login");
        verify(duplicate).kickPlayer("Doubled login");
    }

    @ParameterizedTest(name = "joiner position: {0}")
    @ValueSource(booleans = {false, true})
    void shouldAlwaysKickTheJoiningPlayerRegardlessOfOnlineOrder(boolean joinerFirst) {
        given(commonService.getProperty(SecuritySettings.ANTI_GHOST_PLAYERS)).willReturn(true);
        Player existing = mockPlayerWithName("Ghost");
        Player joiner = mockPlayerWithName("ghost");
        given(commonService.retrieveSingleMessage(joiner, MessageKey.DOUBLE_LOGIN_FIX))
            .willReturn("Doubled login");
        willAnswer(inv -> {
            ((Runnable) inv.getArgument(1)).run();
            return null;
        }).given(bukkitService).scheduleSyncTaskFromOptionallyAsyncTask(eq(joiner), any(Runnable.class));
        Server server = joinerFirst
            ? serverWithPlayers(joiner, existing)
            : serverWithPlayers(existing, joiner);

        withBukkitServer(server, () -> listener.onDuplicateNameJoin(joinEventFor(joiner)));

        verify(joiner).kickPlayer("Doubled login");
        verify(existing, never()).kickPlayer(anyString());
    }

    @Test
    void shouldNotKickPlayersWithUniqueNames() {
        given(commonService.getProperty(SecuritySettings.ANTI_GHOST_PLAYERS)).willReturn(true);
        Player first = mockPlayerWithName("Alice");
        Player second = mockPlayerWithName("Bob");

        withBukkitServer(serverWithPlayers(first, second),
            () -> listener.onDuplicateNameJoin(joinEventFor(second)));

        verify(first, never()).kickPlayer(anyString());
        verify(second, never()).kickPlayer(anyString());
        verify(commonService, never()).retrieveSingleMessage(any(), any(MessageKey.class));
    }

    @Test
    void shouldIgnorePlayersWithoutName() {
        given(commonService.getProperty(SecuritySettings.ANTI_GHOST_PLAYERS)).willReturn(true);
        Player nameless = mockPlayerWithName(null);
        Player named = mockPlayerWithName("Alice");

        withBukkitServer(serverWithPlayers(nameless, named),
            () -> listener.onDuplicateNameJoin(joinEventFor(named)));

        verify(nameless, never()).kickPlayer(anyString());
        verify(named, never()).kickPlayer(anyString());
        verify(commonService, never()).retrieveSingleMessage(any(), any(MessageKey.class));
    }

    @Test
    void shouldHandleMissingOnlinePlayersCollection() {
        given(commonService.getProperty(SecuritySettings.ANTI_GHOST_PLAYERS)).willReturn(true);
        Server server = mockInline(Server.class);
        doReturn(null).when(server).getOnlinePlayers();

        withBukkitServer(server, () -> listener.onDuplicateNameJoin(mockInline(PlayerJoinEvent.class)));

        verify(commonService, never()).retrieveSingleMessage(any(), any(MessageKey.class));
    }

    private void withBukkitServer(Server server, Runnable action) {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE))) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            action.run();
        }
    }

    private static Server serverWithPlayers(Player... players) {
        Server server = mockInline(Server.class);
        doReturn(Arrays.asList(players)).when(server).getOnlinePlayers();
        return server;
    }

    private static PlayerJoinEvent joinEventFor(Player player) {
        PlayerJoinEvent event = mockInline(PlayerJoinEvent.class);
        given(event.getPlayer()).willReturn(player);
        return event;
    }
}
