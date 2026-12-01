package fr.xephi.authme.listener;

import com.destroystokyo.paper.event.player.PlayerConnectionCloseEvent;
import com.destroystokyo.paper.profile.PlayerProfile;
import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.service.PreJoinDialogService;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;

import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentMap;

import static fr.xephi.authme.listener.PaperDialogFlowTestSupport.inlineMock;
import static fr.xephi.authme.listener.PaperDialogFlowTestSupport.setField;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/** Focused checks for the direct UUID lookup on connection close. */
class PaperDialogFlowListenerCloseTest {

    @Test
    void closeRetiresOnlyTheSessionMatchingTheEventUuid() throws Exception {
        PaperDialogFlowListener listener = newListener();
        PreJoinDialogService preJoinDialogService = inlineMock(PreJoinDialogService.class);
        setField(listener, "preJoinDialogService", preJoinDialogService);

        UUID closingId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();
        // The unrelated connection is disconnected too: a full sweep would wrongly retire it.
        PlayerConfigurationConnection closing = connection("Bobby", closingId, false);
        PlayerConfigurationConnection other = connection("Bobby", otherId, false);
        CompletableFuture<String> closingFuture = new CompletableFuture<>();
        CompletableFuture<String> otherFuture = new CompletableFuture<>();
        sessions(listener).put(closing, 1L);
        sessions(listener).put(other, 2L);
        byUuid(listener).put(closingId, closing);
        byUuid(listener).put(otherId, other);
        pending(listener).put(1L, closingFuture);
        pending(listener).put(2L, otherFuture);

        try (var bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE))) {
            listener.onPlayerConnectionClose(closeEvent(closingId, "Bobby"));
        }

        verify(preJoinDialogService).retireSession(1L);
        verify(preJoinDialogService, never()).retireSession(2L);
        assertThat(sessions(listener).containsKey(closing), is(false));
        assertThat(sessions(listener).get(other), is(2L));
        assertThat(byUuid(listener).containsKey(closingId), is(false));
        assertThat(byUuid(listener).get(otherId), is(other));
        assertThat("the blocked configuration thread must be released", closingFuture.isDone(), is(true));
        assertThat(otherFuture.isDone(), is(false));
    }

    @Test
    void closeWithoutMatchingSessionDoesNotMutateExistingSessions() throws Exception {
        PaperDialogFlowListener listener = newListener();
        PreJoinDialogService preJoinDialogService = inlineMock(PreJoinDialogService.class);
        setField(listener, "preJoinDialogService", preJoinDialogService);
        ProxySessionManager proxySessionManager = inlineMock(ProxySessionManager.class);
        setField(listener, "proxySessionManager", proxySessionManager);

        UUID otherId = UUID.randomUUID();
        PlayerConfigurationConnection other = connection("Bobby", otherId, true);
        CompletableFuture<String> otherFuture = new CompletableFuture<>();
        sessions(listener).put(other, 2L);
        byUuid(listener).put(otherId, other);
        pending(listener).put(2L, otherFuture);

        try (var bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE))) {
            listener.onPlayerConnectionClose(closeEvent(UUID.randomUUID(), "Bobby"));
        }

        verify(preJoinDialogService, never()).retireSession(2L);
        verify(proxySessionManager).removeLoginRequest("Bobby");
        assertThat(sessions(listener).get(other), is(2L));
        assertThat(byUuid(listener).get(otherId), is(other));
        assertThat(pending(listener).get(2L), is(otherFuture));
        assertThat(otherFuture.isDone(), is(false));
    }

    private static PaperDialogFlowListener newListener() throws ReflectiveOperationException {
        PaperDialogFlowListener listener = new PaperDialogFlowListener();
        setField(listener, "proxySessionManager", inlineMock(ProxySessionManager.class));
        return listener;
    }

    private static PlayerConfigurationConnection connection(String name, UUID id, boolean connected) {
        PlayerProfile profile = mock(PlayerProfile.class, withSettings().mockMaker(MockMakers.INLINE));
        given(profile.getId()).willReturn(id);
        given(profile.getName()).willReturn(name);
        PlayerConfigurationConnection connection =
            mock(PlayerConfigurationConnection.class, withSettings().mockMaker(MockMakers.INLINE));
        given(connection.getProfile()).willReturn(profile);
        given(connection.isConnected()).willReturn(connected);
        return connection;
    }

    private static PlayerConnectionCloseEvent closeEvent(UUID id, String name) {
        return new PlayerConnectionCloseEvent(id, name,
            new InetSocketAddress(InetAddress.getLoopbackAddress(), 25565), false);
    }

    @SuppressWarnings("unchecked")
    private static ConcurrentMap<PlayerConfigurationConnection, Long> sessions(PaperDialogFlowListener listener)
        throws ReflectiveOperationException {
        return (ConcurrentMap<PlayerConfigurationConnection, Long>) field(listener, "connectionSessions").get(listener);
    }

    @SuppressWarnings("unchecked")
    private static ConcurrentMap<UUID, PlayerConfigurationConnection> byUuid(PaperDialogFlowListener listener)
        throws ReflectiveOperationException {
        return (ConcurrentMap<UUID, PlayerConfigurationConnection>) field(listener, "connectionsByUuid").get(listener);
    }

    @SuppressWarnings("unchecked")
    private static ConcurrentMap<Long, CompletableFuture<String>> pending(PaperDialogFlowListener listener)
        throws ReflectiveOperationException {
        return (ConcurrentMap<Long, CompletableFuture<String>>) field(listener, "pendingLoginResponses").get(listener);
    }

    private static Field field(PaperDialogFlowListener listener, String name) throws ReflectiveOperationException {
        Field field = PaperDialogFlowListener.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
