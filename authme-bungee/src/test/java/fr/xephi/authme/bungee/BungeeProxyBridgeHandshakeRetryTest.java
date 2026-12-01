package fr.xephi.authme.bungee;

import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Drives handshake retries with a manually executed scheduler; no sleeps and no network. */
class BungeeProxyBridgeHandshakeRetryTest {

    private static final int RETRY_CAP = 10;

    private final List<Runnable> tasks = new ArrayList<>();
    private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    private final ProxyServer proxyServer = mock(ProxyServer.class);
    private final Logger logger = mock(Logger.class);
    private final ServerInfo authServer = mock(ServerInfo.class);
    private BungeeProxyBridge bridge;

    @BeforeEach
    void setUp() throws Exception {
        PluginManager pluginManager = mock(PluginManager.class);
        given(proxyServer.getPluginManager()).willReturn(pluginManager);
        given(pluginManager.getPlugin("packetevents")).willReturn(null);
        given(proxyServer.getServers()).willReturn(Map.of());
        given(authServer.getName()).willReturn("lobby");
        given(authServer.getPlayers()).willReturn(List.of());
        bridge = new BungeeProxyBridge(proxyServer, logger, ProxyTestFixtures.configuration(),
            new BungeeAuthenticationStore(), null);
        doAnswer(invocation -> {
            tasks.add(invocation.getArgument(0));
            return mock(ScheduledFuture.class);
        }).when(scheduler).schedule(any(Runnable.class), eq(1L), eq(TimeUnit.SECONDS));
        Field field = BungeeProxyBridge.class.getDeclaredField("retryScheduler");
        field.setAccessible(true);
        field.set(bridge, scheduler);
    }

    @Test
    void shouldGiveUpAfterRetryCapAndWarnOnce() throws Exception {
        given(proxyServer.getServers()).willReturn(Map.of("lobby", authServer));
        bridge.broadcastProxyStartedHandshake();
        assertEquals(1, tasks.size());

        for (int i = 0; i < RETRY_CAP; ++i) {
            tasks.get(i).run();
        }

        assertEquals(RETRY_CAP, tasks.size(), "no retry beyond the cap");
        verify(authServer, never()).sendData(
            eq(BungeeProxyBridge.AUTHME_CHANNEL), any(byte[].class), eq(false));
        verify(logger, times(1)).warning(argThat((String m) -> m.contains("Gave up") && m.contains("lobby")));
        assertTrue(retries().isEmpty());
        bridge.shutdown();
    }

    @Test
    void shouldCancelPendingRetryOnShutdown() throws Exception {
        given(proxyServer.getServers()).willReturn(Map.of("lobby", authServer));
        bridge.broadcastProxyStartedHandshake();
        assertEquals(1, tasks.size());

        bridge.shutdown();
        tasks.get(0).run();

        assertEquals(1, tasks.size());
        verify(authServer, never()).sendData(
            eq(BungeeProxyBridge.AUTHME_CHANNEL), any(byte[].class), eq(false));
        verify(logger, never()).warning(argThat((String m) -> m.contains("Gave up")));
    }

    @Test
    void shouldInvalidatePendingRetryOnReload() throws Exception {
        given(proxyServer.getServers()).willReturn(Map.of("lobby", authServer));
        bridge.broadcastProxyStartedHandshake();
        assertEquals(1, tasks.size());

        bridge.reload(ProxyTestFixtures.configuration());
        tasks.get(0).run();

        verify(authServer, never()).sendData(
            eq(BungeeProxyBridge.AUTHME_CHANNEL), any(byte[].class), eq(false));
        assertEquals(2, tasks.size(), "only the fresh post-reload retry may remain");
        bridge.shutdown();
    }

    @Test
    void shouldNotRescheduleAfterSuccessfulRetry() throws Exception {
        given(proxyServer.getServers()).willReturn(Map.of("lobby", authServer));
        bridge.broadcastProxyStartedHandshake();
        given(authServer.getPlayers()).willReturn(List.of(mock(ProxiedPlayer.class)));

        tasks.get(0).run();

        assertEquals(1, tasks.size());
        verify(authServer, times(1)).sendData(
            eq(BungeeProxyBridge.AUTHME_CHANNEL), any(byte[].class), eq(false));
        assertTrue(retries().isEmpty());
        assertTrue(notified().contains("lobby"));
        verify(logger, never()).warning(argThat((String m) -> m.contains("Gave up")));
        bridge.shutdown();
    }

    @Test
    void shouldReleaseOwnedTokenWhenGenerationMismatch() throws Exception {
        given(proxyServer.getServers()).willReturn(Map.of("lobby", authServer));
        bridge.broadcastProxyStartedHandshake();
        assertEquals(1, tasks.size());
        AtomicInteger staged = retries().get("lobby");

        // A reload cancels while a racing schedule inserts its token after the clear.
        java.lang.reflect.Method cancel =
            BungeeProxyBridge.class.getDeclaredMethod("cancelHandshakeRetries");
        cancel.setAccessible(true);
        cancel.invoke(bridge);
        retries().put("lobby", staged);

        tasks.get(0).run();

        assertTrue(retries().isEmpty(), "generation-mismatch task must release its own token");

        // A later retry can be scheduled for the same server.
        bridge.broadcastProxyStartedHandshake();
        assertEquals(2, tasks.size(), "a later retry must be schedulable");
        bridge.shutdown();
    }

    private Map<String, AtomicInteger> retries() throws Exception {
        return ProxyTestFixtures.state(bridge, "handshakeRetriesPending");
    }

    private Set<String> notified() throws Exception {
        return ProxyTestFixtures.state(bridge, "notifiedAuthServers");
    }
}
