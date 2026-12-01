package fr.xephi.authme.velocity;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.event.player.configuration.PlayerEnteredConfigurationEvent;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.util.GameProfile;
import com.velocitypowered.api.util.UuidUtils;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
class VelocityIssue3090Test {
    private static final UUID PREMIUM_UUID = UUID.fromString("8d6d0684-d8b4-4d40-8d2d-0dd4df5555c8");
    @Test
    void shouldSendPremiumUuidInPerformLoginToNonAuthBackendDuringConfiguration() {
        ProxyTestFixtures.PremiumFixture fixture = new ProxyTestFixtures.PremiumFixture(true);
        fixture.recordPremiumName();
        GameProfile original = new GameProfile(PREMIUM_UUID, "Alice", List.of());
        GameProfileRequestEvent profileEvent = fixture.profileRequest(original);
        assertEquals(UuidUtils.generateOfflinePlayerUuid("Alice"), profileEvent.getGameProfile().getId());
        fixture.bridge.onPlayerEnteredConfiguration(
            new PlayerEnteredConfigurationEvent(fixture.player, fixture.currentServer));
        assertPerformLoginCarriesPremiumUuid(fixture.currentServer);
    }
    private static void assertPerformLoginCarriesPremiumUuid(ServerConnection connection) {
        ArgumentCaptor<byte[]> payload = ArgumentCaptor.forClass(byte[].class);
        verify(connection).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), payload.capture());
        ProxyTestFixtures.assertPerformLogin(payload.getValue(), "alice", "test-secret", PREMIUM_UUID);
    }
}
