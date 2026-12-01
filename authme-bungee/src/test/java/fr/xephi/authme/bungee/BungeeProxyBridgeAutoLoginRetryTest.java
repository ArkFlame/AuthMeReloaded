package fr.xephi.authme.bungee;

import fr.xephi.authme.bungee.premium.PremiumVerificationManager;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.ServerSwitchEvent;
import net.md_5.bungee.api.plugin.PluginManager;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Drives auto-login retries with a manual scheduler to pin the verified premium UUID. */
class BungeeProxyBridgeAutoLoginRetryTest {

    private static final UUID VERIFIED_UUID = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    @Test
    void shouldReuseVerifiedPremiumUuidOnEveryRetry() throws Exception {
        ProxyServer proxyServer = mock(ProxyServer.class);
        Logger logger = mock(Logger.class);
        PluginManager pluginManager = mock(PluginManager.class);
        given(proxyServer.getPluginManager()).willReturn(pluginManager);
        given(pluginManager.getPlugin("packetevents")).willReturn(null);
        given(proxyServer.getServers()).willReturn(Map.of());

        ServerInfo authServerInfo = mock(ServerInfo.class);
        given(authServerInfo.getName()).willReturn("lobby");
        ServerInfo targetServer = mock(ServerInfo.class);
        given(targetServer.getName()).willReturn("survival");

        ProxiedPlayer player = mock(ProxiedPlayer.class);
        given(player.getName()).willReturn("Alice");
        Server currentServer = mock(Server.class);
        given(currentServer.getInfo()).willReturn(targetServer);
        given(player.getServer()).willReturn(currentServer);
        given(proxyServer.getPlayer("alice")).willReturn(player);

        BungeeAuthenticationStore store = new BungeeAuthenticationStore();
        store.markAuthenticated("Alice");
        BungeeProxyBridge bridge = new BungeeProxyBridge(proxyServer, logger,
            ProxyTestFixtures.configuration(), store, null);

        // First two lookups are the join peek and the initial send; further lookups would lose the UUID.
        PremiumVerificationManager verificationManager = mock(PremiumVerificationManager.class);
        given(verificationManager.getVerifiedPremiumUuid("alice"))
            .willReturn(VERIFIED_UUID, VERIFIED_UUID, (UUID) null);
        ProxyTestFixtures.setField(bridge, "premiumVerificationManager", verificationManager);

        List<Runnable> tasks = new ArrayList<>();
        ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
        doAnswer(invocation -> {
            tasks.add(invocation.getArgument(0));
            return mock(ScheduledFuture.class);
        }).when(scheduler).schedule(any(Runnable.class), eq(1L), eq(TimeUnit.SECONDS));
        ProxyTestFixtures.setField(bridge, "retryScheduler", scheduler);

        ServerSwitchEvent event = mock(ServerSwitchEvent.class);
        given(event.getPlayer()).willReturn(player);
        given(event.getFrom()).willReturn(authServerInfo);

        bridge.onServerSwitch(event);
        assertEquals(1, tasks.size(), "one auto-login retry should be scheduled");
        tasks.get(0).run();

        ArgumentCaptor<byte[]> payloads = ArgumentCaptor.forClass(byte[].class);
        verify(targetServer, times(2))
            .sendData(eq(BungeeProxyBridge.AUTHME_CHANNEL), payloads.capture(), eq(false));
        for (byte[] payload : payloads.getAllValues()) {
            ProxyTestFixtures.assertPerformLoginPayload(payload, "alice", "test-secret", VERIFIED_UUID);
        }
        // The retry must not consume the verified UUID again.
        verify(verificationManager, times(2)).getVerifiedPremiumUuid("alice");
        bridge.shutdown();
    }
}
