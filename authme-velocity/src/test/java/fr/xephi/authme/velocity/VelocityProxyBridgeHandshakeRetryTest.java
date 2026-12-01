package fr.xephi.authme.velocity;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
/** Drives handshake retries with a manually executed scheduler; no sleeps and no network. */
class VelocityProxyBridgeHandshakeRetryTest {
    private static final int RETRY_CAP = 10;
    private final ProxyServer proxyServer = mock(ProxyServer.class);
    private final Logger logger = mock(Logger.class);
    private final RegisteredServer authServer = mock(RegisteredServer.class);
    private final ServerInfo authServerInfo = mock(ServerInfo.class);
    private VelocityProxyBridge bridge;
    private ProxyTestFixtures.ManualRetryScheduler scheduler;
    @BeforeEach
    void setUp() throws Exception {
        given(authServer.getServerInfo()).willReturn(authServerInfo);
        given(authServerInfo.getName()).willReturn("lobby");
        given(authServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(false);
        given(proxyServer.getAllServers()).willReturn(java.util.List.of(authServer));
        bridge = new VelocityProxyBridge(proxyServer, logger, ProxyTestFixtures.configuration(true, false),
            new VelocityAuthenticationStore(), null);
        scheduler = new ProxyTestFixtures.ManualRetryScheduler(bridge);
    }
    private void broadcastHandshake() throws Exception {
        Method method = VelocityProxyBridge.class.getDeclaredMethod("broadcastProxyStartedHandshake");
        method.setAccessible(true);
        method.invoke(bridge);
    }
    @Test
    void shouldGiveUpAfterRetryCapAndWarnOnce() throws Exception {
        broadcastHandshake();
        assertEquals(1, scheduler.tasks.size());
        for (int i = 0; i < RETRY_CAP; ++i) {
            scheduler.tasks.get(i).run();
        }
        assertEquals(RETRY_CAP, scheduler.tasks.size(), "no retry beyond the cap");
        verify(authServer, times(RETRY_CAP + 1)).sendPluginMessage(
            eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
        verify(logger, times(1)).warn(argThat(m -> m.contains("Gave up") && m.contains("lobby")));
        assertTrue(retries().isEmpty());
        bridge.shutdown();
    }
    @Test
    void shouldCancelPendingRetryOnShutdown() throws Exception {
        broadcastHandshake();
        assertEquals(1, scheduler.tasks.size());
        bridge.shutdown();
        scheduler.tasks.get(0).run();
        assertEquals(1, scheduler.tasks.size());
        verify(authServer, times(1)).sendPluginMessage(
            eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
        verify(logger, never()).warn(argThat(m -> m.contains("Gave up")));
    }
    @Test
    void shouldInvalidatePendingRetryOnReload() throws Exception {
        broadcastHandshake();
        assertEquals(1, scheduler.tasks.size());
        bridge.reload(ProxyTestFixtures.configuration(true, false));
        scheduler.tasks.get(0).run();
        verify(authServer, times(1)).sendPluginMessage(
            eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
        assertEquals(1, scheduler.tasks.size(), "reload must not leave a stale retry behind");
        bridge.shutdown();
    }
    @Test
    void shouldNotRescheduleAfterSuccessfulRetry() throws Exception {
        broadcastHandshake();
        given(authServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willReturn(true);
        scheduler.tasks.get(0).run();
        assertEquals(1, scheduler.tasks.size());
        verify(authServer, times(2)).sendPluginMessage(
            eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class));
        assertTrue(retries().isEmpty());
        assertTrue(notified().contains("lobby"));
        verify(logger, never()).warn(argThat(m -> m.contains("Gave up")));
        bridge.shutdown();
    }
    private Map<String, AtomicInteger> retries() throws Exception {
        return ProxyTestFixtures.state(bridge, "handshakeRetriesPending");
    }
    private Set<String> notified() throws Exception {
        return ProxyTestFixtures.state(bridge, "notifiedAuthServers");
    }
}
