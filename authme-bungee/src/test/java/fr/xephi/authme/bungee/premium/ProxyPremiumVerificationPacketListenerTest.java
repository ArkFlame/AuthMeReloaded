package fr.xephi.authme.bungee.premium;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.github.retrooper.packetevents.protocol.player.User;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

class ProxyPremiumVerificationPacketListenerTest {

    private static final UUID MOJANG_UUID = UUID.fromString("8d6d0684-d8b4-4d40-8d2d-0dd4df5555c8");

    private final ProxyPremiumLoginVerifier loginVerifier = new ProxyPremiumLoginVerifier("test", message -> { });

    @AfterEach
    void shutDownVerifier() {
        loginVerifier.shutdown();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldHandleVerificationBasedOnConnectionState(boolean nameConnected) {
        List<String> failures = new ArrayList<>();
        ProxyPremiumVerificationPacketListener listener = new ProxyPremiumVerificationPacketListener(
            name -> true, name -> false, failures::add, loginVerifier, name -> nameConnected, message -> { });

        listener.onVerificationCompleted("notch", Optional.of(MOJANG_UUID), true);

        if (nameConnected) {
            assertNull(loginVerifier.getVerifiedUuid("notch"));
            assertEquals(List.of("notch"), failures);
        } else {
            assertEquals(MOJANG_UUID, loginVerifier.getVerifiedUuid("notch"));
            assertEquals(List.of(), failures);
        }
    }

    @Test
    void shouldBuildStableConnectionKeyForUserWithoutAddress() {
        User user = mock(User.class);

        String key = ProxyPremiumVerificationPacketListener.connectionKey(user);

        assertNotNull(key);
        assertEquals(key, ProxyPremiumVerificationPacketListener.connectionKey(user));
        assertFalse(key.equals(ProxyPremiumVerificationPacketListener.connectionKey(mock(User.class))));
    }
}
