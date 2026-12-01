package fr.xephi.authme.proxy;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Contract tests for the shared proxy wire format; the payload layout must not drift. */
class ProxyMessagesTest {

    @ParameterizedTest(name = "perform.login with {0}")
    @MethodSource("performLoginCases")
    void shouldEncodePerformLoginWithExactWireLayout(String label, String name, long timestamp,
                                                     UUID uuid, String hmac,
                                                     String encodedUuid, String encodedHmac) {
        byte[] payload = ProxyMessages.performLogin(
            ProxyMessageType.PERFORM_LOGIN.id(), name, timestamp, uuid, hmac);

        ByteArrayDataInput input = ByteStreams.newDataInput(payload);
        assertEquals("perform.login", input.readUTF());
        assertEquals(name, input.readUTF());
        assertEquals(timestamp, input.readLong());
        assertEquals(encodedUuid, input.readUTF());
        assertEquals(encodedHmac, input.readUTF());
    }

    private static Stream<Arguments> performLoginCases() {
        UUID uuid = UUID.fromString("11111111-2222-3333-4444-555555555555");
        return Stream.of(
            Arguments.of("all fields", "Notch", 1234L, uuid, "abc123", uuid.toString(), "abc123"),
            Arguments.of("null uuid and hmac", "Jeb_", 0L, null, null, "", ""));
    }

    @Test
    void shouldEncodeProxyStarted() {
        byte[] payload = ProxyMessages.proxyStarted("bungee-1");

        ByteArrayDataInput input = ByteStreams.newDataInput(payload);
        assertEquals("proxy.started", input.readUTF());
        assertEquals("bungee-1", input.readUTF());
        assertNotNull(payload);
    }
}
