package fr.xephi.authme.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.event.EventManager;
import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.event.player.configuration.PlayerEnterConfigurationEvent;
import com.velocitypowered.api.event.player.configuration.PlayerEnteredConfigurationEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelRegistrar;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import com.velocitypowered.api.util.GameProfile;
import fr.xephi.authme.velocity.events.AuthMeVelocityLoginEvent;
import fr.xephi.authme.velocity.events.AuthMeVelocityLogoutEvent;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
class VelocityProxyBridgeTest {

    private static final Set<String> COMMANDS =
        Set.of("/login", "/register", "/l", "/reg", "/email", "/captcha", "/2fa", "/totp", "/log");

    @Mock
    private ProxyServer proxyServer;

    @Mock
    private Logger logger;

    @Mock
    private ChannelRegistrar channelRegistrar;

    @Mock
    private PluginMessageEvent pluginMessageEvent;

    @Mock
    private ServerConnection sourceConnection;

    @Mock
    private Player player;

    @Mock
    private ServerConnection currentServer;

    @Mock
    private RegisteredServer authServer;

    @Mock
    private RegisteredServer nonAuthServer;

    @Mock
    private ServerInfo authServerInfo;

    @Mock
    private ServerInfo nonAuthServerInfo;

    @Mock
    private ConnectionRequestBuilder connectionRequest;

    @Mock
    private CommandExecuteEvent commandEvent;

    @Mock
    private PlayerChatEvent chatEvent;

    @Mock
    private CommandSource consoleSource;

    @Mock
    private EventManager eventManager;

    @Captor
    private ArgumentCaptor<byte[]> payloadCaptor;

    @Test
    void shouldRegisterAuthMeChannel() {
        given(proxyServer.getChannelRegistrar()).willReturn(channelRegistrar);

        VelocityProxyBridge bridge = newBridge();
        bridge.registerChannels();

        verify(channelRegistrar).register(VelocityProxyBridge.AUTHME_CHANNEL, VelocityProxyBridge.AUTHME_LEGACY_CHANNEL);
    }

    @Test
    void shouldUnregisterChannelsOnShutdown() {
        given(proxyServer.getChannelRegistrar()).willReturn(channelRegistrar);

        VelocityProxyBridge bridge = newBridge();
        bridge.registerChannels();
        bridge.shutdown();

        verify(channelRegistrar).unregister(VelocityProxyBridge.AUTHME_CHANNEL,
            VelocityProxyBridge.AUTHME_LEGACY_CHANNEL);
    }

    @Test
    void shouldNotRetryStartupHandshakeAfterShutdown() {
        given(proxyServer.getChannelRegistrar()).willReturn(channelRegistrar);
        given(proxyServer.getAllServers()).willReturn(List.of(authServer));
        stubAuthServer();
        given(authServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(false);

        VelocityProxyBridge bridge = newBridge();
        ProxyTestFixtures.ManualRetryScheduler scheduler = new ProxyTestFixtures.ManualRetryScheduler(bridge);
        bridge.registerChannels();
        bridge.shutdown();

        // The initial handshake send failed: shutdown must cancel the single scheduled retry.
        // Running it must neither resend the handshake nor schedule another retry.
        assertEquals(1, scheduler.tasks.size());
        scheduler.runAll();
        assertEquals(1, scheduler.tasks.size(), "shutdown must not reschedule a handshake retry");
        verify(authServer, times(1)).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
    }

    @Test
    void shouldFlushPremiumNamesBeforeRetrySchedulerShutdown() throws Exception {
        try (MockedConstruction<PremiumNames> constructed = mockConstruction(PremiumNames.class)) {
            VelocityProxyBridge bridge = newBridge();
            PremiumNames premiumNames = constructed.constructed().get(0);
            ScheduledExecutorService retryScheduler = mock(ScheduledExecutorService.class);
            ProxyTestFixtures.setField(bridge, "retryScheduler", retryScheduler);

            bridge.shutdown();

            InOrder order = inOrder(premiumNames, retryScheduler);
            order.verify(premiumNames).shutdown();
            order.verify(retryScheduler).shutdownNow();
            verify(premiumNames, times(1)).shutdown();
        }
    }

    @Test
    void shouldFlushPremiumNamesOnceAcrossRepeatedShutdown() throws Exception {
        try (MockedConstruction<PremiumNames> constructed = mockConstruction(PremiumNames.class)) {
            VelocityProxyBridge bridge = newBridge();
            PremiumNames premiumNames = constructed.constructed().get(0);

            bridge.shutdown();
            bridge.shutdown();

            verify(premiumNames, times(1)).shutdown();
        }
    }

    @Test
    void shouldFallBackToServerConnectionForDeferredHandshake() {
        given(player.getUsername()).willReturn("Alice");
        given(player.getCurrentServer()).willReturn(Optional.of(currentServer));
        given(currentServer.getServer()).willReturn(authServer);
        stubAuthServer();
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(false);
        given(authServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);

        VelocityProxyBridge bridge = newBridge();
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        verify(currentServer).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
        verify(authServer).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
    }

    @Test
    void shouldTrackAuthenticatedPlayerAndForwardPerformLoginOnServerConnect() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubPlayerOnAuthServer("Alice");
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        verify(pluginMessageEvent).setResult(any(PluginMessageEvent.ForwardResult.class));
        // Two messages are sent: proxy.started handshake (first) and perform.login (second)
        verify(currentServer, times(2)).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), payloadCaptor.capture());
        ProxyTestFixtures.assertPerformLogin(payloadCaptor.getValue(), "alice", "test-secret", null);
    }

    @Test
    void shouldIgnoreAlreadyHandledPluginMessage() {
        given(pluginMessageEvent.getResult()).willReturn(PluginMessageEvent.ForwardResult.handled());

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);

        verify(pluginMessageEvent, never()).getIdentifier();
        verify(pluginMessageEvent, never()).setResult(any());
    }

    @Test
    void shouldIgnoreUnknownMessageTypes() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("unknown-type", "hub"));
        given(player.getUsername()).willReturn("Alice");
        stubAuthServer();

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        verify(currentServer, never()).sendPluginMessage(any(), any(byte[].class));
    }

    @Test
    void shouldIgnoreNameBearingMessageWithEmptyPlayerName() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", ""));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubAuthServer();

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);

        verify(pluginMessageEvent).setResult(PluginMessageEvent.ForwardResult.handled());
        verify(proxyServer, never()).getPlayer(anyString());
    }

    @Test
    void shouldIgnoreMalformedPluginMessagePayload() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(new byte[] {0});

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);

        verify(pluginMessageEvent).setResult(PluginMessageEvent.ForwardResult.handled());
        verify(proxyServer, never()).getPlayer(anyString());
    }

    @Test
    void shouldIgnorePayloadWithInvalidModifiedUtf() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.invalidUtfPayload());

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);

        verify(pluginMessageEvent).setResult(PluginMessageEvent.ForwardResult.handled());
        verify(proxyServer, never()).getPlayer(anyString());
    }

    @Test
    void shouldIgnorePluginMessageWithNullIdentifier() {
        given(pluginMessageEvent.getResult()).willReturn(PluginMessageEvent.ForwardResult.forward());

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);

        // Not an AuthMe channel: leave forwarding untouched and do no player work.
        verify(pluginMessageEvent, never()).setResult(any());
        verify(proxyServer, never()).getPlayer(anyString());
    }

    @Test
    void shouldKeepSessionWhenDuplicateConnectionWithSameNameDisconnects() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubPlayerOnAuthServer("Alice");
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);
        Player duplicate = mock(Player.class);
        given(duplicate.getUsername()).willReturn("Alice");
        given(proxyServer.getPlayer("Alice")).willReturn(Optional.of(player));

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onDisconnect(new DisconnectEvent(duplicate, DisconnectEvent.LoginStatus.PRE_SERVER_JOIN));
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        verify(currentServer, times(2)).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), payloadCaptor.capture());
        ProxyTestFixtures.assertPerformLogin(payloadCaptor.getValue(), "alice", "test-secret", null);
    }

    @Test
    void shouldDropSessionWhenPlayerDisconnects() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        given(player.getUsername()).willReturn("Alice");
        stubAuthServer();

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        verify(currentServer, never()).sendPluginMessage(any(), any(byte[].class));
    }

    @Test
    void shouldRedirectPlayerOnLogoutWhenConfigured() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("logout", "Alice"));
        given(sourceConnection.getServer()).willReturn(nonAuthServer);
        stubNonAuthServer();
        given(proxyServer.getPlayer("alice")).willReturn(Optional.of(player));
        given(proxyServer.getServer("limbo")).willReturn(Optional.of(nonAuthServer));
        given(player.createConnectionRequest(nonAuthServer)).willReturn(connectionRequest);

        VelocityProxyBridge bridge = new VelocityProxyBridge(
            proxyServer, logger, new VelocityProxyConfiguration(Set.of("lobby"), false, true,
                "Authentication required.", true, true, "limbo", true,
                Set.of("/login", "/register"), true, "", "", false),
            new VelocityAuthenticationStore(), null);
        given(proxyServer.getEventManager()).willReturn(eventManager);
        bridge.onPluginMessage(pluginMessageEvent);

        verify(eventManager).fireAndForget(any(AuthMeVelocityLogoutEvent.class));
        verify(connectionRequest).fireAndForget();
    }

    @Test
    void shouldBlockAndNotForwardClientPluginMessageOnAuthMeChannel() {
        given(pluginMessageEvent.getResult()).willReturn(PluginMessageEvent.ForwardResult.forward());
        given(pluginMessageEvent.getIdentifier()).willReturn(VelocityProxyBridge.AUTHME_CHANNEL);
        given(pluginMessageEvent.getSource()).willReturn(player);

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);

        verify(pluginMessageEvent).setResult(PluginMessageEvent.ForwardResult.handled());
    }

    @Test
    void shouldCancelPendingLoginOnExplicitAck() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubPlayerOnAuthServer("Alice");
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);
        given(proxyServer.getPlayer("alice")).willReturn(Optional.of(player));

        VelocityProxyBridge bridge = newBridge();
        given(proxyServer.getEventManager()).willReturn(eventManager);
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        // Now backend sends the explicit ACK
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("perform.login.ack", "Alice"));
        bridge.onPluginMessage(pluginMessageEvent);

        // After ACK, proxyServer.getPlayer should have been called twice
        // (one for the AuthMeVelocityLoginEvent and the other by sendAutoLoginIfAlreadySwitched,
        // not by any retry) — the pending login was cancelled before any retry could fire.
        verify(proxyServer, times(2)).getPlayer("alice");
        verify(eventManager).fireAndForget(any(AuthMeVelocityLoginEvent.class));
    }

    @Test
    void shouldStayCancelledAfterDuplicateAcks() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubPlayerOnAuthServer("Alice");
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);
        given(proxyServer.getPlayer("alice")).willReturn(Optional.of(player));
        given(proxyServer.getEventManager()).willReturn(eventManager);

        VelocityProxyBridge bridge = newBridge();
        ProxyTestFixtures.ManualRetryScheduler scheduler = new ProxyTestFixtures.ManualRetryScheduler(bridge);
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("perform.login.ack", "Alice"));
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onPluginMessage(pluginMessageEvent);

        // The ACK cancelled the pending login: running its scheduled retry must send nothing.
        scheduler.runAll();
        verify(currentServer, times(2))
            .sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
    }

    @Test
    void shouldCancelPendingLoginOnImplicitAckFromNonAuthServer() {
        stubIncomingPluginMessage();
        stubPlayerOnAuthServer("Alice");
        stubNonAuthServer();
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);
        given(proxyServer.getPlayer("alice")).willReturn(Optional.of(player));

        VelocityProxyBridge bridge = newBridge();

        // Mark authenticated via auth server login
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        given(proxyServer.getEventManager()).willReturn(eventManager);
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        // Backend confirms auto-login with a login message from the non-auth server
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(nonAuthServer);
        bridge.onPluginMessage(pluginMessageEvent);

        // Pending is now cancelled; proxyServer.getPlayer was called twice
        // (one for the AuthMeVelocityLoginEvent calling and the other by sendAutoLoginIfAlreadySwitched),
        // not again by any retry.
        verify(proxyServer, times(2)).getPlayer("alice");
    }

    @Test
    void shouldNotMarkPlayerAuthenticatedIfLoginComesFromNonAuthServer() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(nonAuthServer);
        stubNonAuthServer();
        given(player.getUsername()).willReturn("Alice");
        stubAuthServer();

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        verify(currentServer, never()).sendPluginMessage(any(), any(byte[].class));
    }

    @Test
    void shouldDenySwitchToNonAuthServerForUnauthenticatedPlayer() {
        given(player.getUsername()).willReturn("Alice");
        given(player.getCurrentServer()).willReturn(Optional.of(currentServer));
        stubNonAuthServer();

        VelocityProxyBridge bridge = newBridge();
        ServerPreConnectEvent event = new ServerPreConnectEvent(player, nonAuthServer, authServer);

        bridge.onServerPreConnect(event);

        assertFalse(event.getResult().isAllowed());
        verify(player).sendMessage(Component.text("Authentication required.", net.kyori.adventure.text.format.NamedTextColor.RED));
    }

    @Test
    void shouldDenySwitchRedirectedAwayFromAuthServerForUnauthenticatedPlayer() {
        given(player.getUsername()).willReturn("Alice");
        stubAuthServer();
        given(player.getCurrentServer()).willReturn(Optional.of(currentServer));
        stubNonAuthServer();

        VelocityProxyBridge bridge = newBridge();
        ServerPreConnectEvent event = new ServerPreConnectEvent(player, authServer, authServer);
        event.setResult(ServerPreConnectEvent.ServerResult.allowed(nonAuthServer));

        bridge.onServerPreConnect(event);

        assertFalse(event.getResult().isAllowed());
    }

    @Test
    void shouldAllowSwitchRedirectedToAuthServerForUnauthenticatedPlayer() {
        given(player.getUsername()).willReturn("Alice");
        stubAuthServer();

        VelocityProxyBridge bridge = newBridge();
        ServerPreConnectEvent event = new ServerPreConnectEvent(player, nonAuthServer);
        event.setResult(ServerPreConnectEvent.ServerResult.allowed(authServer));

        bridge.onServerPreConnect(event);

        assertTrue(event.getResult().isAllowed());
    }

    @Test
    void shouldDisconnectPlayerOnInitialJoinToNonAuthServerWhenSwitchRequiresAuth() {
        given(player.getUsername()).willReturn("Alice");
        given(player.getCurrentServer()).willReturn(Optional.empty());
        stubNonAuthServer();

        VelocityProxyBridge bridge = newBridge();
        ServerPreConnectEvent event = new ServerPreConnectEvent(player, nonAuthServer);

        bridge.onServerPreConnect(event);

        assertFalse(event.getResult().isAllowed());
        verify(player).disconnect(Component.text("Authentication required.", net.kyori.adventure.text.format.NamedTextColor.RED));
    }

    @Test
    void shouldNotForwardPerformLoginForUnauthenticatedPlayer() {
        given(player.getUsername()).willReturn("Alice");
        stubNonAuthServer();

        VelocityProxyBridge bridge = newBridge();
        bridge.onServerConnected(new ServerConnectedEvent(player, nonAuthServer, null));

        verify(currentServer, never()).sendPluginMessage(any(), any(byte[].class));
    }

    @Test
    void shouldFirePremiumLoginEventWhenPremiumPlayerAuthenticatesOnAuthServer() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(
            ProxyTestFixtures.message("premium.set", "Alice"),
            ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubAuthServer();
        given(proxyServer.getPlayer("alice")).willReturn(Optional.of(player));
        given(proxyServer.getEventManager()).willReturn(eventManager);

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onPluginMessage(pluginMessageEvent);

        ArgumentCaptor<AuthMeVelocityLoginEvent> eventCaptor = ArgumentCaptor.forClass(AuthMeVelocityLoginEvent.class);
        verify(eventManager).fireAndForget(eventCaptor.capture());
        assertSame(player, eventCaptor.getValue().getPlayer());
        assertTrue(eventCaptor.getValue().isPremium());
    }

    @Test
    void shouldForwardPerformLoginWhenSwitchingFromAuthServerToNonAuthServer() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubAuthServer();
        stubNonAuthServer();
        given(player.getUsername()).willReturn("Alice");
        given(player.getCurrentServer()).willReturn(Optional.of(currentServer));
        given(currentServer.getServer()).willReturn(nonAuthServer);
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onServerConnected(new ServerConnectedEvent(player, nonAuthServer, authServer));

        verify(currentServer).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), payloadCaptor.capture());
        ProxyTestFixtures.assertPerformLogin(payloadCaptor.getValue(), "alice", "test-secret", null);
    }

    @ParameterizedTest(name = "config-phase auto-login scenario {index}")
    @MethodSource("configPhaseAutoLoginScenarios")
    void shouldSendConfigPhaseAutoLogin(Consumer<VelocityProxyBridgeTest> scenario) {
        scenario.accept(this);
        verify(currentServer).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), payloadCaptor.capture());
        ProxyTestFixtures.assertPerformLogin(payloadCaptor.getValue(), "alice", "test-secret", null);
    }

    private static Stream<Consumer<VelocityProxyBridgeTest>> configPhaseAutoLoginScenarios() {
        return Stream.<Consumer<VelocityProxyBridgeTest>>of(
            // authenticated player entering the auth server
            t -> {
                given(t.player.getUsername()).willReturn("Alice");
                given(t.currentServer.getServer()).willReturn(t.authServer);
                t.stubAuthServer();
                given(t.currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
                    .willReturn(true);
                VelocityProxyBridge bridge = newBridgeWithAuthenticatedStore(t);
                bridge.onPlayerEnteredConfiguration(new PlayerEnteredConfigurationEvent(t.player, t.currentServer));
            },
            // authenticated player switching to a non-auth server
            t -> {
                given(t.player.getUsername()).willReturn("Alice");
                given(t.currentServer.getServer()).willReturn(t.nonAuthServer);
                t.stubNonAuthServer();
                given(t.currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
                    .willReturn(true);
                VelocityProxyBridge bridge = newBridgeWithAuthenticatedStore(t);
                bridge.onPlayerEnterConfiguration(new PlayerEnterConfigurationEvent(t.player, t.currentServer));
            }
        );
    }

    @ParameterizedTest(name = "no config-phase auto-login scenario {index}")
    @MethodSource("noConfigPhaseAutoLoginScenarios")
    void shouldNotSendConfigPhaseAutoLogin(Consumer<VelocityProxyBridgeTest> scenario) {
        scenario.accept(this);
        verify(currentServer, never()).sendPluginMessage(any(), any(byte[].class));
    }

    private static Stream<Consumer<VelocityProxyBridgeTest>> noConfigPhaseAutoLoginScenarios() {
        return Stream.<Consumer<VelocityProxyBridgeTest>>of(
            // unauthenticated player entering the auth server
            t -> {
                given(t.player.getUsername()).willReturn("Alice");
                given(t.currentServer.getServer()).willReturn(t.authServer);
                t.stubAuthServer();
                t.newBridge().onPlayerEnteredConfiguration(new PlayerEnteredConfigurationEvent(t.player, t.currentServer));
            },
            // authenticated player entering a non-auth server normally
            t -> {
                given(t.player.getUsername()).willReturn("Alice");
                given(t.currentServer.getServer()).willReturn(t.nonAuthServer);
                t.stubNonAuthServer();
                newBridgeWithAuthenticatedStore(t)
                    .onPlayerEnteredConfiguration(new PlayerEnteredConfigurationEvent(t.player, t.currentServer));
            },
            // entered configuration without a server connection
            t -> newBridgeWithAuthenticatedStore(t)
                .onPlayerEnteredConfiguration(new PlayerEnteredConfigurationEvent(t.player, null))
        );
    }

    private static VelocityProxyBridge newBridgeWithAuthenticatedStore(VelocityProxyBridgeTest test) {
        VelocityAuthenticationStore store = new VelocityAuthenticationStore();
        store.markAuthenticated("alice");
        return new VelocityProxyBridge(test.proxyServer, test.logger,
            ProxyTestFixtures.configuration(true, false, COMMANDS), store, null);
    }

    // --- Command blocking tests ---

    @Test
    void shouldBlockNonWhitelistedCommandForUnauthenticatedPlayer() {
        given(commandEvent.getCommandSource()).willReturn(player);
        given(commandEvent.getCommand()).willReturn("spawn");
        stubPlayerOnAuthServer("alice");

        VelocityProxyBridge bridge = newBridge();
        bridge.onCommandExecute(commandEvent);

        verify(commandEvent).setResult(CommandExecuteEvent.CommandResult.denied());
    }

    @ParameterizedTest(name = "allow command scenario {index}")
    @MethodSource("allowedCommandScenarios")
    void shouldAllowCommandWhenNotBlocked(Function<VelocityProxyBridgeTest, VelocityProxyBridge> scenario) {
        VelocityProxyBridge bridge = scenario.apply(this);
        bridge.onCommandExecute(commandEvent);

        verify(commandEvent, never()).setResult(any());
    }

    private static Stream<Function<VelocityProxyBridgeTest, VelocityProxyBridge>> allowedCommandScenarios() {
        return Stream.<Function<VelocityProxyBridgeTest, VelocityProxyBridge>>of(
            // whitelisted command from an unauthenticated player on the auth server
            t -> {
                given(t.commandEvent.getCommandSource()).willReturn(t.player);
                given(t.commandEvent.getCommand()).willReturn("login secret");
                given(t.player.getUsername()).willReturn("alice");
                given(t.player.getCurrentServer()).willReturn(Optional.of(t.currentServer));
                given(t.currentServer.getServer()).willReturn(t.authServer);
                t.stubAuthServer();
                return t.newBridge();
            },
            // already authenticated player
            t -> {
                given(t.commandEvent.getCommandSource()).willReturn(t.player);
                given(t.player.getUsername()).willReturn("alice");
                given(t.player.getCurrentServer()).willReturn(Optional.of(t.currentServer));
                given(t.currentServer.getServer()).willReturn(t.authServer);
                t.stubAuthServer();
                return newBridgeWithAuthenticatedStore(t);
            },
            // player connected to a non-auth server
            t -> {
                given(t.commandEvent.getCommandSource()).willReturn(t.player);
                given(t.player.getCurrentServer()).willReturn(Optional.of(t.currentServer));
                given(t.currentServer.getServer()).willReturn(t.nonAuthServer);
                t.stubNonAuthServer();
                return t.newBridge();
            },
            // player with no current server
            t -> {
                given(t.commandEvent.getCommandSource()).willReturn(t.player);
                given(t.player.getCurrentServer()).willReturn(Optional.empty());
                return t.newBridge();
            },
            // command source is not a player
            t -> {
                given(t.commandEvent.getCommandSource()).willReturn(t.consoleSource);
                return t.newBridge();
            },
            // command blocking disabled in the configuration
            t -> {
                VelocityProxyConfiguration config = new VelocityProxyConfiguration(
                    Set.of("lobby"), false, true, "Authentication required.", false, false, "",
                    false, Set.of("/login"), true, "", "", false);
                return new VelocityProxyBridge(t.proxyServer, t.logger, config,
                    new VelocityAuthenticationStore(), null);
            }
        );
    }

    // --- Chat blocking tests ---

    @Test
    void shouldBlockChatForUnauthenticatedPlayer() {
        given(chatEvent.getPlayer()).willReturn(player);
        stubPlayerOnAuthServer("alice");

        VelocityProxyBridge bridge = newBridge();
        bridge.onPlayerChat(chatEvent);

        verify(chatEvent).setResult(PlayerChatEvent.ChatResult.denied());
    }

    @ParameterizedTest(name = "allow chat scenario {index}")
    @MethodSource("allowedChatScenarios")
    void shouldAllowChatWhenNotBlocked(Function<VelocityProxyBridgeTest, VelocityProxyBridge> scenario) {
        VelocityProxyBridge bridge = scenario.apply(this);
        bridge.onPlayerChat(chatEvent);

        verify(chatEvent, never()).setResult(any());
    }

    private static Stream<Function<VelocityProxyBridgeTest, VelocityProxyBridge>> allowedChatScenarios() {
        return Stream.<Function<VelocityProxyBridgeTest, VelocityProxyBridge>>of(
            // already authenticated player on the auth server
            t -> {
                given(t.chatEvent.getPlayer()).willReturn(t.player);
                given(t.player.getUsername()).willReturn("alice");
                given(t.player.getCurrentServer()).willReturn(Optional.of(t.currentServer));
                given(t.currentServer.getServer()).willReturn(t.authServer);
                t.stubAuthServer();
                return newBridgeWithAuthenticatedStore(t);
            },
            // player connected to a non-auth server
            t -> {
                given(t.chatEvent.getPlayer()).willReturn(t.player);
                given(t.player.getCurrentServer()).willReturn(Optional.of(t.currentServer));
                given(t.currentServer.getServer()).willReturn(t.nonAuthServer);
                t.stubNonAuthServer();
                return t.newBridge();
            },
            // player with no current server
            t -> {
                given(t.chatEvent.getPlayer()).willReturn(t.player);
                given(t.player.getCurrentServer()).willReturn(Optional.empty());
                return t.newBridge();
            },
            // chat blocking disabled in the configuration
            t -> {
                VelocityProxyConfiguration config = new VelocityProxyConfiguration(
                    Set.of("lobby"), false, true, "Authentication required.", false, false, "",
                    true, Set.of("/login"), false, "", "", false);
                return new VelocityProxyBridge(t.proxyServer, t.logger, config,
                    new VelocityAuthenticationStore(), null);
            }
        );
    }

    @Test
    void shouldForceOnlineModeAfterChunkedPremiumListResync() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.chunkPayload(0, true, "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubAuthServer();

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);

        PreLoginEvent event = new PreLoginEvent(mock(InboundConnection.class), "Alice", null);
        bridge.onPreLogin(event);

        assertEquals(PreLoginEvent.PreLoginComponentResult.forceOnlineMode().toString(), event.getResult().toString());
    }

    @Test
    void shouldDiscardPremiumListWithMissingChunk() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData())
            .willReturn(ProxyTestFixtures.chunkPayload(0, true, "Alice"), ProxyTestFixtures.chunkPayload(0, false, "Bob"),
                ProxyTestFixtures.chunkPayload(2, true, "Carol"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubAuthServer();

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onPluginMessage(pluginMessageEvent);

        PreLoginEvent aliceLogin = new PreLoginEvent(mock(InboundConnection.class), "Alice", null);
        bridge.onPreLogin(aliceLogin);
        PreLoginEvent carolLogin = new PreLoginEvent(mock(InboundConnection.class), "Carol", null);
        bridge.onPreLogin(carolLogin);

        assertEquals(PreLoginEvent.PreLoginComponentResult.forceOnlineMode().toString(), aliceLogin.getResult().toString());
        assertEquals(PreLoginEvent.PreLoginComponentResult.allowed().toString(), carolLogin.getResult().toString());
    }

    @Test
    void shouldCancelPendingPremiumVerificationWhenForcedOnlineLoginNeverCompletes() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("premium.pending.set", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubAuthServer();

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);

        PreLoginEvent firstAttempt = new PreLoginEvent(mock(InboundConnection.class), "Alice", null);
        bridge.onPreLogin(firstAttempt);
        // Mojang rejected the unlicensed client; Velocity fires no event for that, the player just reconnects
        PreLoginEvent secondAttempt = new PreLoginEvent(mock(InboundConnection.class), "Alice", null);
        bridge.onPreLogin(secondAttempt);
        PreLoginEvent thirdAttempt = new PreLoginEvent(mock(InboundConnection.class), "Alice", null);
        bridge.onPreLogin(thirdAttempt);

        assertEquals(PreLoginEvent.PreLoginComponentResult.forceOnlineMode().toString(), firstAttempt.getResult().toString());
        assertEquals(PreLoginEvent.PreLoginComponentResult.allowed().toString(), secondAttempt.getResult().toString());
        assertEquals(PreLoginEvent.PreLoginComponentResult.allowed().toString(), thirdAttempt.getResult().toString());
    }

    @Test
    void shouldPersistNonChunkedPremiumListToCache(@TempDir Path tempDir) throws Exception {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.listPayload("Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubAuthServer();

        VelocityProxyBridge bridge = new VelocityProxyBridge(proxyServer, logger, ProxyTestFixtures.configuration(true, false, COMMANDS), new VelocityAuthenticationStore(), tempDir);
        bridge.onPluginMessage(pluginMessageEvent);

        ProxyTestFixtures.awaitFile(tempDir, "premium_names.cache", 5);
        Path cacheFile = tempDir.resolve("premium_names.cache");
        assertTrue(Files.exists(cacheFile), "premium cache file should be written");
        assertTrue(Files.readString(cacheFile).contains("alice"),
            "premium cache file should contain the normalized name");
        bridge.shutdown();

        VelocityProxyBridge restarted = new VelocityProxyBridge(proxyServer, logger, ProxyTestFixtures.configuration(true, false, COMMANDS), new VelocityAuthenticationStore(), tempDir);
        PreLoginEvent event = new PreLoginEvent(mock(InboundConnection.class), "Alice", null);
        restarted.onPreLogin(event);
        restarted.shutdown();

        assertEquals(PreLoginEvent.PreLoginComponentResult.forceOnlineMode().toString(), event.getResult().toString());
    }

    @Test
    void shouldKeepPendingPremiumVerificationAcrossEnrollmentKickDisconnect() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("premium.pending.set", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubAuthServer();
        given(player.getUsername()).willReturn("Alice");
        given(proxyServer.getPlayer("Alice")).willReturn(Optional.of(player));

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);

        // /premium enrollment kicks the player; Velocity fires this disconnect before the reconnect.
        bridge.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));

        PreLoginEvent reconnect = new PreLoginEvent(mock(InboundConnection.class), "Alice", null);
        bridge.onPreLogin(reconnect);

        assertEquals(PreLoginEvent.PreLoginComponentResult.forceOnlineMode().toString(),
            reconnect.getResult().toString());
    }

    @Test
    void shouldNotResendAutoLoginAfterExplicitLogoutOfVerifiedPremiumPlayer() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("premium.pending.set", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubAuthServer();
        given(proxyServer.getPlayer("Alice")).willReturn(Optional.empty());

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onGameProfileRequest(new GameProfileRequestEvent(mock(InboundConnection.class),
            new GameProfile(UUID.fromString("8d6d0684-d8b4-4d40-8d2d-0dd4df5555c8"), "Alice", List.of()), true));

        stubPlayerOnAuthServer("Alice");
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("logout", "Alice"));
        given(sourceConnection.getServer()).willReturn(nonAuthServer);
        stubNonAuthServer();
        given(proxyServer.getPlayer("alice")).willReturn(Optional.of(player));
        bridge.onPluginMessage(pluginMessageEvent);

        // The next switch after /logout must not re-send perform.login for the cleared premium UUID.
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        verify(currentServer, times(2))
            .sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
    }

    @Test
    void shouldNotMarkAuthenticatedOnAckWithoutPendingAutoLogin() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("perform.login.ack", "Alice"));
        given(sourceConnection.getServer()).willReturn(nonAuthServer);
        stubNonAuthServer();
        given(player.getUsername()).willReturn("Alice");
        given(player.getCurrentServer()).willReturn(Optional.of(currentServer));
        given(currentServer.getServer()).willReturn(nonAuthServer);

        VelocityProxyBridge bridge = newBridge();
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onServerConnected(new ServerConnectedEvent(player, nonAuthServer, null));

        // A stale/duplicate ACK must not authenticate the name for its next connection.
        verify(currentServer, never()).sendPluginMessage(any(), any(byte[].class));
    }

    @Test
    void shouldCancelPendingAutoLoginRetriesWhenReloadDisablesAutoLogin() {
        stubIncomingPluginMessage();
        given(pluginMessageEvent.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        given(sourceConnection.getServer()).willReturn(authServer);
        stubPlayerOnAuthServer("Alice");
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);

        VelocityProxyBridge bridge = newBridge();
        ProxyTestFixtures.ManualRetryScheduler scheduler = new ProxyTestFixtures.ManualRetryScheduler(bridge);
        bridge.onPluginMessage(pluginMessageEvent);
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        bridge.reload(ProxyTestFixtures.configuration(false, false));
        scheduler.runAll();

        // Only the handshake and the initial perform.login were sent; the retry is cancelled.
        verify(currentServer, times(2))
            .sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
    }

    private void stubAuthServer() {
        given(authServer.getServerInfo()).willReturn(authServerInfo);
        given(authServerInfo.getName()).willReturn("lobby");
    }
    private void stubPlayerOnAuthServer(String username) {
        given(player.getUsername()).willReturn(username);
        given(player.getCurrentServer()).willReturn(Optional.of(currentServer));
        given(currentServer.getServer()).willReturn(authServer);
        stubAuthServer();
    }

    private void stubNonAuthServer() {
        given(nonAuthServer.getServerInfo()).willReturn(nonAuthServerInfo);
        given(nonAuthServerInfo.getName()).willReturn("survival");
    }

    private VelocityProxyBridge newBridge() {
        return new VelocityProxyBridge(proxyServer, logger,
            ProxyTestFixtures.configuration(true, false, COMMANDS), new VelocityAuthenticationStore(), null);
    }

    private void stubIncomingPluginMessage() {
        given(pluginMessageEvent.getResult()).willReturn(PluginMessageEvent.ForwardResult.forward());
        given(pluginMessageEvent.getIdentifier()).willReturn(VelocityProxyBridge.AUTHME_CHANNEL);
        given(pluginMessageEvent.getSource()).willReturn(sourceConnection);
    }
}
