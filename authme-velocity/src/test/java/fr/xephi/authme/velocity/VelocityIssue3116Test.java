package fr.xephi.authme.velocity;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteStreams;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.messages.ChannelRegistrar;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.Logger;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class VelocityIssue3116Test {

    @Test
    void shouldRetryStartupHandshakeWithoutWaitingForFirstPlayerConnection() throws InterruptedException {
        ProxyServer proxyServer = mock(ProxyServer.class);
        Logger logger = mock(Logger.class);
        ChannelRegistrar registrar = mock(ChannelRegistrar.class);
        RegisteredServer authServer = mock(RegisteredServer.class);
        ServerInfo serverInfo = mock(ServerInfo.class);

        given(proxyServer.getChannelRegistrar()).willReturn(registrar);
        given(proxyServer.getAllServers()).willReturn(List.of(authServer));
        given(authServer.getServerInfo()).willReturn(serverInfo);
        given(serverInfo.getName()).willReturn("lobby");
        // No player is connected to the backend: the first send fails, a retry must still happen.
        given(authServer.getPlayersConnected()).willReturn(List.of());
        CountDownLatch retrySent = new CountDownLatch(1);
        AtomicInteger sends = new AtomicInteger();
        given(authServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
            .willAnswer(invocation -> {
                boolean sent = sends.getAndIncrement() > 0;
                if (sent) {
                    retrySent.countDown();
                }
                return sent;
            });

        VelocityProxyBridge bridge = new VelocityProxyBridge(proxyServer, logger,
            ProxyTestFixtures.configuration(true, false), new VelocityAuthenticationStore(), null);
        try {
            bridge.registerChannels();

            assertTrue(retrySent.await(4, TimeUnit.SECONDS), "startup handshake retry should be sent");
            ArgumentCaptor<byte[]> payloads = ArgumentCaptor.forClass(byte[].class);
            verify(authServer, times(2))
                .sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), payloads.capture());
            ByteArrayDataInput input = ByteStreams.newDataInput(payloads.getValue());
            assertEquals("proxy.started", input.readUTF());
            assertEquals("velocity", input.readUTF());
        } finally {
            bridge.shutdown();
        }
    }
}
