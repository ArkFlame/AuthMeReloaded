package fr.xephi.authme.velocity;
import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.util.GameProfile;
import com.velocitypowered.api.util.UuidUtils;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
/**
 * Regression coverage for issue #3126: premium login with {@code keepOfflineUuidCompatibility}
 * must not change the identity the client uses for tamed entities and skin heads.
 */
class Velocity3126Test {
    private static final UUID PREMIUM_UUID = UUID.fromString("8d6d0684-d8b4-4d40-8d2d-0dd4df5555c8");
    private static final UUID OFFLINE_UUID = UuidUtils.generateOfflinePlayerUuid("Alice");
    /**
     * The proxy-side UUID chain is correct: the backend and the client are given the offline UUID,
     * the premium UUID is kept for authentication and the Mojang skin properties survive the rewrite.
     */
    @Test
    void shouldForwardOfflineUuidToBackendAndKeepPremiumIdentityForVerification() {
        ProxyTestFixtures.PremiumFixture fixture = new ProxyTestFixtures.PremiumFixture(true);
        fixture.recordPremiumName();
        GameProfileRequestEvent profileEvent = fixture.profileRequest(new GameProfile(PREMIUM_UUID, "Alice",
            List.of(new GameProfile.Property("textures", "skin-value", "skin-signature"))));
        GameProfile forwardedProfile = profileEvent.getGameProfile();
        assertEquals(OFFLINE_UUID, forwardedProfile.getId());
        assertEquals(1, forwardedProfile.getProperties().size());
        GameProfile.Property skin = forwardedProfile.getProperties().get(0);
        assertEquals("textures", skin.getName());
        assertEquals("skin-value", skin.getValue());
        assertEquals("skin-signature", skin.getSignature());
        given(fixture.player.getCurrentServer()).willReturn(java.util.Optional.of(fixture.currentServer));
        fixture.bridge.onServerConnected(new ServerConnectedEvent(fixture.player, fixture.gameServer, null));
        ArgumentCaptor<byte[]> payload = ArgumentCaptor.forClass(byte[].class);
        verify(fixture.currentServer).sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), payload.capture());
        ProxyTestFixtures.assertPerformLogin(payload.getValue(), "alice", "test-secret", PREMIUM_UUID);
    }
    /** Control case: without offline compatibility the premium UUID is forwarded, so online mode is required. */
    @Test
    void shouldStillForceOnlineModeWhenOfflineUuidCompatibilityIsDisabled() {
        ProxyTestFixtures.PremiumFixture fixture = new ProxyTestFixtures.PremiumFixture(false);
        fixture.recordPremiumName();
        PreLoginEvent event = new PreLoginEvent(mock(InboundConnection.class), "Alice", null);
        fixture.bridge.onPreLogin(event);
        assertEquals(PreLoginEvent.PreLoginComponentResult.forceOnlineMode().toString(),
            event.getResult().toString());
    }
}
