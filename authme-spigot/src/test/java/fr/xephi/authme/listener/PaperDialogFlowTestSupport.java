package fr.xephi.authme.listener;

import com.destroystokyo.paper.profile.PlayerProfile;
import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.SessionService;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import net.kyori.adventure.audience.Audience;
import org.mockito.MockMakers;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentMap;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

/** Reflection and mock helpers shared by the {@link PaperDialogFlowListener} tests. */
final class PaperDialogFlowTestSupport {
    static final long SESSION_ID = 42L;
    static final String PLAYER_NAME = "Bobby";
    private PaperDialogFlowTestSupport() {
    }
    static PlayerConfigurationConnection mockConnection(String playerName) {
        return mockConnection(playerName, null);
    }
    static PlayerConfigurationConnection mockConnection(String playerName, Audience audience) {
        PlayerProfile profile = mock(PlayerProfile.class);
        given(profile.getName()).willReturn(playerName);
        PlayerConfigurationConnection connection = mock(PlayerConfigurationConnection.class);
        given(connection.getProfile()).willReturn(profile);
        if (audience != null) {
            given(connection.getAudience()).willReturn(audience);
        }
        return connection;
    }
    static void setField(PaperDialogFlowListener listener, String fieldName, Object value)
        throws ReflectiveOperationException {
        Field field = PaperDialogFlowListener.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(listener, value);
    }
    @SuppressWarnings("unchecked")
    static ConcurrentMap<PlayerConfigurationConnection, Long> connectionSessions(
        PaperDialogFlowListener listener) throws ReflectiveOperationException {
        Field field = PaperDialogFlowListener.class.getDeclaredField("connectionSessions");
        field.setAccessible(true);
        return (ConcurrentMap<PlayerConfigurationConnection, Long>) field.get(listener);
    }
    @SuppressWarnings("unchecked")
    static ConcurrentMap<UUID, PlayerConfigurationConnection> connectionsByUuid(
        PaperDialogFlowListener listener) throws ReflectiveOperationException {
        Field field = PaperDialogFlowListener.class.getDeclaredField("connectionsByUuid");
        field.setAccessible(true);
        return (ConcurrentMap<UUID, PlayerConfigurationConnection>) field.get(listener);
    }
    @SuppressWarnings("unchecked")
    static ConcurrentMap<Long, CompletableFuture<String>> pendingResponses(
        PaperDialogFlowListener listener, String responseField) throws ReflectiveOperationException {
        Field field = PaperDialogFlowListener.class.getDeclaredField(responseField);
        field.setAccessible(true);
        return (ConcurrentMap<Long, CompletableFuture<String>>) field.get(listener);
    }
    static void invokeBlockingMethod(PaperDialogFlowListener listener, PlayerConfigurationConnection connection,
                                     String methodName, Class<?>... parameterTypes) throws ReflectiveOperationException {
        Method method = PaperDialogFlowListener.class.getDeclaredMethod(methodName, parameterTypes);
        method.setAccessible(true);
        if (parameterTypes.length == 3) {
            method.invoke(listener, connection, SESSION_ID, PLAYER_NAME);
        } else {
            method.invoke(listener, connection, SESSION_ID, PLAYER_NAME, null);
        }
    }
    static <T> T inlineMock(Class<T> type) {
        return mock(type, withSettings().mockMaker(MockMakers.INLINE));
    }

    /** Creates a configure event for the given player, with an optional audience and client address. */
    static AsyncPlayerConnectionConfigureEvent configureEvent(String playerName, UUID playerId, Audience audience,
                                                              InetAddress clientAddress) {
        PlayerProfile profile = inlineMock(PlayerProfile.class);
        given(profile.getId()).willReturn(playerId);
        given(profile.getName()).willReturn(playerName);
        PlayerConfigurationConnection connection = inlineMock(PlayerConfigurationConnection.class);
        given(connection.getProfile()).willReturn(profile);
        if (audience != null) {
            given(connection.getAudience()).willReturn(audience);
        }
        if (clientAddress != null) {
            given(connection.getClientAddress()).willReturn(new InetSocketAddress(clientAddress, 25565));
        }
        AsyncPlayerConnectionConfigureEvent event = inlineMock(AsyncPlayerConnectionConfigureEvent.class);
        given(event.getConnection()).willReturn(connection);
        return event;
    }

    /** Listener plus the five services shared by all "skip pre-join dialog" cases. */
    static final class SkipDialogFixture {
        final PaperDialogFlowListener listener = new PaperDialogFlowListener();
        final CommonService commonService = inlineMock(CommonService.class);
        final PlayerCache playerCache = inlineMock(PlayerCache.class);
        final PreJoinDialogService preJoinDialogService = inlineMock(PreJoinDialogService.class);
        final SessionService sessionService = inlineMock(SessionService.class);
        final ProxySessionManager proxySessionManager = inlineMock(ProxySessionManager.class);

        SkipDialogFixture() throws ReflectiveOperationException {
            setField(listener, "commonService", commonService);
            setField(listener, "playerCache", playerCache);
            setField(listener, "preJoinDialogService", preJoinDialogService);
            setField(listener, "sessionService", sessionService);
            setField(listener, "proxySessionManager", proxySessionManager);
            given(commonService.getProperty(RegistrationSettings.USE_PREJOIN_DIALOG_UI)).willReturn(true);
            given(commonService.getProperty(RestrictionSettings.UNRESTRICTED_NAMES)).willReturn(Set.of());
            given(playerCache.isAuthenticated("bobby")).willReturn(false);
            given(proxySessionManager.shouldResumeSession("bobby")).willReturn(false);
            given(sessionService.hasValidSession("bobby", null)).willReturn(false);
        }
    }
}
