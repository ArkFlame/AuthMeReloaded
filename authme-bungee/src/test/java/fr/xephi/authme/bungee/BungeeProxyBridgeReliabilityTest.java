package fr.xephi.authme.bungee;

import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.PluginMessageEvent;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.plugin.PluginManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Deterministic checks for bounded proxy state and fail-closed message parsing. */
class BungeeProxyBridgeReliabilityTest {

    private final ProxyServer proxyServer = mock(ProxyServer.class);
    private final Logger logger = mock(Logger.class);
    private final ServerInfo authServerInfo = mock(ServerInfo.class);
    private final PluginMessageEvent event = mock(PluginMessageEvent.class);

    private BungeeProxyBridge newBridge() {
        return newBridge(new BungeeAuthenticationStore());
    }

    private BungeeProxyBridge newBridge(BungeeAuthenticationStore store) {
        PluginManager pluginManager = mock(PluginManager.class);
        given(proxyServer.getPluginManager()).willReturn(pluginManager);
        given(pluginManager.getPlugin("packetevents")).willReturn(null);
        given(proxyServer.getServers()).willReturn(Map.of());
        return new BungeeProxyBridge(proxyServer, logger, ProxyTestFixtures.configuration(), store, null);
    }

    @Test
    void shouldClearAllPendingStateOnShutdown() throws Exception {
        BungeeProxyBridge bridge = newBridge();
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
    void shouldNotExceedPendingAutoLoginBound() throws Exception {
        BungeeProxyBridge bridge = newBridge();
        Map<String, AtomicInteger> autoLogins = state(bridge, "pendingAutoLogins");
        for (int i = 0; i < 256; ++i) {
            autoLogins.put("player" + i, new AtomicInteger());
        }
        Method sendAutoLogin = BungeeProxyBridge.class.getDeclaredMethod(
            "sendAutoLogin", String.class, ServerInfo.class);
        sendAutoLogin.setAccessible(true);

        sendAutoLogin.invoke(bridge, "alice", authServerInfo);

        assertEquals(256, autoLogins.size());
        assertFalse(autoLogins.containsKey("alice"));
        verify(authServerInfo, never()).sendData(anyString(), any(byte[].class), eq(false));
        bridge.shutdown();
    }

    @Test
    void shouldPruneStaleHandshakeStateOnReload() throws Exception {
        BungeeProxyBridge bridge = newBridge();
        Set<String> notified = state(bridge, "notifiedAuthServers");
        Map<String, AtomicInteger> retries = state(bridge, "handshakeRetriesPending");
        notified.add("removed");
        retries.put("removed", new AtomicInteger());

        bridge.reload(ProxyTestFixtures.configuration());

        assertFalse(notified.contains("removed"));
        assertFalse(retries.containsKey("removed"));
        bridge.shutdown();
    }

    @Test
    void shouldIgnoreHostilePayloadsWithoutThrowing() {
        byte[] truncated = Arrays.copyOf(ProxyTestFixtures.message("login", "Alice"), 6);
        byte[][] payloads = {
            new byte[0], truncated, {0, 1, (byte) 0x80}, {0x7f, (byte) 0xff}
        };
        given(event.isCancelled()).willReturn(false);
        given(event.getTag()).willReturn(BungeeProxyBridge.AUTHME_CHANNEL);
        given(event.getSender()).willReturn(mock(Server.class));
        BungeeAuthenticationStore store = new BungeeAuthenticationStore();
        BungeeProxyBridge bridge = newBridge(store);

        for (byte[] payload : payloads) {
            given(event.getData()).willReturn(payload);
            assertDoesNotThrow(() -> bridge.onPluginMessage(event));
        }

        assertFalse(store.isAuthenticated("alice"));
        bridge.shutdown();
    }

    @SuppressWarnings("unchecked")
    private static <T> T state(BungeeProxyBridge bridge, String fieldName) throws Exception {
        Field field = BungeeProxyBridge.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (T) field.get(bridge);
    }
}
