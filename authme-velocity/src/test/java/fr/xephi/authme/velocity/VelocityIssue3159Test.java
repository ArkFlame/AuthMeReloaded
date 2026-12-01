package fr.xephi.authme.velocity;

import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class VelocityIssue3159Test {

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldHandleAutoLoginAckAccordingToConfiguration(boolean autoLoginEnabled) throws Exception {
        ProxyServer proxyServer = mock(ProxyServer.class);
        Logger logger = mock(Logger.class);
        PluginMessageEvent event = mock(PluginMessageEvent.class);
        ServerConnection source = mock(ServerConnection.class);
        RegisteredServer authServer = mock(RegisteredServer.class);
        ServerInfo serverInfo = mock(ServerInfo.class);
        VelocityAuthenticationStore store = new VelocityAuthenticationStore();

        given(event.getResult()).willReturn(PluginMessageEvent.ForwardResult.forward());
        given(event.getIdentifier()).willReturn(VelocityProxyBridge.AUTHME_CHANNEL);
        given(event.getSource()).willReturn(source);
        given(event.getData()).willReturn(ProxyTestFixtures.message("perform.login.ack", "Alice"));
        given(source.getServer()).willReturn(authServer);
        given(authServer.getServerInfo()).willReturn(serverInfo);
        given(serverInfo.getName()).willReturn("lobby");

        VelocityProxyBridge bridge = new VelocityProxyBridge(
            proxyServer, logger, ProxyTestFixtures.configuration(autoLoginEnabled, false), store, null);
        // The ACK only counts when it answers an auto-login the bridge actually sent.
        Map<String, AtomicInteger> pending = ProxyTestFixtures.state(bridge, "pendingAutoLogins");
        pending.put("alice", new AtomicInteger(0));
        bridge.onPluginMessage(event);

        if (autoLoginEnabled) {
            assertTrue(store.isAuthenticated("Alice"), "the ACK must mark the auto-logged-in player authenticated");

            Player player = mock(Player.class);
            ServerConnection currentServer = mock(ServerConnection.class);
            PlayerChatEvent chatEvent = mock(PlayerChatEvent.class);
            given(chatEvent.getPlayer()).willReturn(player);
            given(player.getUsername()).willReturn("Alice");
            given(player.getCurrentServer()).willReturn(Optional.of(currentServer));
            given(currentServer.getServer()).willReturn(authServer);

            bridge.onPlayerChat(chatEvent);
            verify(chatEvent, never()).setResult(any());
        } else {
            assertFalse(store.isAuthenticated("Alice"));
        }
    }
}
