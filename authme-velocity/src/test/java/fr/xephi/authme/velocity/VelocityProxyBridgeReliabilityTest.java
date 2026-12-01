package fr.xephi.authme.velocity;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteStreams;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.player.configuration.PlayerEnteredConfigurationEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Deterministic checks for duplicate callbacks, shutdown cleanup and bounded proxy state. */
class VelocityProxyBridgeReliabilityTest {

    private final ProxyServer proxyServer = mock(ProxyServer.class);
    private final Logger logger = mock(Logger.class);
    private final Player player = mock(Player.class);
    private final ServerConnection currentServer = mock(ServerConnection.class);
    private final RegisteredServer authServer = mock(RegisteredServer.class);
    private final ServerInfo authServerInfo = mock(ServerInfo.class);
    private final PluginMessageEvent event = mock(PluginMessageEvent.class);

    private VelocityProxyBridge newBridge(VelocityAuthenticationStore store) {
        return new VelocityProxyBridge(proxyServer, logger, ProxyTestFixtures.configuration(true, false),
            store, null);
    }

    private VelocityProxyBridge newBridge() {
        return newBridge(new VelocityAuthenticationStore());
    }

    @Test
    void shouldClearAllPendingStateOnShutdown() throws Exception {
        VelocityProxyBridge bridge = newBridge();
        Map<String, AtomicInteger> autoLogins = state(bridge, "pendingAutoLogins");
        Set<String> premium = state(bridge, "pendingPremiumUsernames");
        Set<String> notified = state(bridge, "notifiedAuthServers");
        Map<String, AtomicInteger> retries = state(bridge, "handshakeRetriesPending");
        for (int i = 0; i < 300; ++i) {
            autoLogins.put("player" + i, new AtomicInteger());
            premium.add("player" + i);
            notified.add("server" + i);
            retries.put("server" + i, new AtomicInteger());
        }

        bridge.shutdown();

        assertTrue(autoLogins.isEmpty());
        assertTrue(premium.isEmpty());
        assertTrue(notified.isEmpty());
        assertTrue(retries.isEmpty());
    }

    @Test
    void shouldSendPerformLoginOnlyOnceForConfigPhaseAndConnectCallbacks() {
        given(player.getUsername()).willReturn("Alice");
        given(player.getCurrentServer()).willReturn(Optional.of(currentServer));
        given(currentServer.getServer()).willReturn(authServer);
        given(authServer.getServerInfo()).willReturn(authServerInfo);
        given(authServerInfo.getName()).willReturn("lobby");
        given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);
        VelocityAuthenticationStore store = new VelocityAuthenticationStore();
        store.markAuthenticated("alice");
        VelocityProxyBridge bridge = newBridge(store);

        bridge.onPlayerEnteredConfiguration(new PlayerEnteredConfigurationEvent(player, currentServer));
        bridge.onServerConnected(new ServerConnectedEvent(player, authServer, null));

        org.mockito.ArgumentCaptor<byte[]> captor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(currentServer, atLeastOnce()).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), captor.capture());
        int performLogins = 0;
        for (byte[] payload : captor.getAllValues()) {
            ByteArrayDataInput input = ByteStreams.newDataInput(payload);
            if ("perform.login".equals(input.readUTF())) {
                ++performLogins;
            }
        }
        assertEquals(1, performLogins);
        bridge.shutdown();
    }

    @Test
    void shouldIgnoreMessagesAfterShutdown() {
        given(event.getResult()).willReturn(PluginMessageEvent.ForwardResult.forward());
        given(event.getIdentifier()).willReturn(VelocityProxyBridge.AUTHME_CHANNEL);
        given(event.getData()).willReturn(ProxyTestFixtures.message("login", "Alice"));
        VelocityProxyBridge bridge = newBridge();
        bridge.shutdown();

        bridge.onPluginMessage(event);

        verify(event, never()).setResult(any(PluginMessageEvent.ForwardResult.class));
    }

    @Test
    void shouldIgnoreHostilePayloadsWithoutThrowing() {
        given(event.getResult()).willReturn(PluginMessageEvent.ForwardResult.forward());
        given(event.getIdentifier()).willReturn(VelocityProxyBridge.AUTHME_CHANNEL);
        given(event.getSource()).willReturn(mock(ServerConnection.class));
        VelocityProxyBridge bridge = newBridge();

        for (byte[] payload : new byte[][]{{0, 1, (byte) 0x80}, {0x7f, (byte) 0xff}}) {
            given(event.getData()).willReturn(payload);
            assertDoesNotThrow(() -> bridge.onPluginMessage(event));
        }

        org.mockito.ArgumentCaptor<PluginMessageEvent.ForwardResult> results =
            org.mockito.ArgumentCaptor.forClass(PluginMessageEvent.ForwardResult.class);
        verify(event, atLeastOnce()).setResult(results.capture());
        assertTrue(results.getAllValues().stream().noneMatch(PluginMessageEvent.ForwardResult::isAllowed));
        bridge.shutdown();
    }

    @Test
    void shouldBoundPendingPremiumUsernames() throws Exception {
        given(event.getResult()).willReturn(PluginMessageEvent.ForwardResult.forward());
        given(event.getIdentifier()).willReturn(VelocityProxyBridge.AUTHME_CHANNEL);
        given(event.getSource()).willReturn(mock(ServerConnection.class));
        given(event.getData()).willReturn(ProxyTestFixtures.message("premium.pending.set", "Alice"));
        VelocityProxyBridge bridge = newBridge();
        Set<String> pending = state(bridge, "pendingPremiumUsernames");
        for (int i = 0; i < 256; ++i) {
            pending.add("player" + i);
        }

        bridge.onPluginMessage(event);

        assertEquals(256, pending.size());
        assertFalse(pending.contains("alice"));
        bridge.shutdown();
    }

    @SuppressWarnings("unchecked")
    private static <T> T state(VelocityProxyBridge bridge, String fieldName) throws Exception {
        Field field = VelocityProxyBridge.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (T) field.get(bridge);
    }
}
