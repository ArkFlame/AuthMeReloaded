package fr.xephi.authme.velocity;

import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import fr.xephi.authme.proxy.ProxyConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class VelocityProxyConfigurationTest {

    @Test
    void shouldAgreeWithSharedConfiguration() {
        ServerInfo authInfo = mock(ServerInfo.class);
        given(authInfo.getName()).willReturn("Lobby");
        RegisteredServer authServer = mock(RegisteredServer.class);
        given(authServer.getServerInfo()).willReturn(authInfo);
        ServerInfo otherInfo = mock(ServerInfo.class);
        given(otherInfo.getName()).willReturn("survival");
        RegisteredServer otherServer = mock(RegisteredServer.class);
        given(otherServer.getServerInfo()).willReturn(otherInfo);

        VelocityProxyConfiguration velocity = new VelocityProxyConfiguration(
            Set.of(" Lobby "), false, false, "Authentication required.", false, false,
            "LIMBO", true, Set.of("LOGIN"), true, "lobby", "secret", false);
        ProxyConfiguration shared = new ProxyConfiguration(
            Set.of(" Lobby "), false, true, Set.of("LOGIN"), true, false,
            "Authentication required.", false, false, "LIMBO", "lobby", "secret", false);

        assertTrue(velocity.isAuthServer(authServer));
        assertFalse(velocity.isAuthServer(otherServer));
        assertEquals(shared.isAuthServer("lobby"), velocity.isAuthServer(authServer));
        assertEquals(shared.isWhitelistedCommand("/login"), velocity.isWhitelistedCommand("/login"));
        assertTrue(velocity.isWhitelistedCommand("login"));
        assertFalse(velocity.isWhitelistedCommand("spawn"));
        assertEquals(shared.authServers(), velocity.authServers());
        assertEquals("limbo", velocity.sendOnLogoutTarget());
    }
}
