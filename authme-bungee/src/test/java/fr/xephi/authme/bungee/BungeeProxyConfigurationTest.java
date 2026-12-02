package fr.xephi.authme.bungee;

import fr.xephi.authme.proxy.ProxyConfiguration;
import net.md_5.bungee.api.config.ServerInfo;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class BungeeProxyConfigurationTest {

    @Test
    void shouldAgreeWithSharedConfiguration() {
        ServerInfo authServer = mock(ServerInfo.class);
        given(authServer.getName()).willReturn("Lobby");
        ServerInfo otherServer = mock(ServerInfo.class);
        given(otherServer.getName()).willReturn("survival");

        BungeeProxyConfiguration bungee = new BungeeProxyConfiguration(
            Set.of(" Lobby "), false, true, Set.of("LOGIN"), true, false,
            "Authentication required.", false, false, "LIMBO", "lobby", "secret", false);
        ProxyConfiguration shared = new ProxyConfiguration(
            Set.of(" Lobby "), false, true, Set.of("LOGIN"), true, false,
            "Authentication required.", false, false, "LIMBO", "lobby", "secret", false);

        assertTrue(bungee.isAuthServer(authServer));
        assertFalse(bungee.isAuthServer(otherServer));
        assertEquals(shared.isAuthServer("lobby"), bungee.isAuthServer(authServer));
        assertEquals(shared.isWhitelistedCommand("/login"), bungee.isWhitelistedCommand("/login"));
        assertTrue(bungee.isWhitelistedCommand("login"));
        assertFalse(bungee.isWhitelistedCommand("spawn"));
        assertEquals(shared.authServers(), bungee.authServers());
        assertEquals("limbo", bungee.sendOnLogoutTarget());
    }
}
