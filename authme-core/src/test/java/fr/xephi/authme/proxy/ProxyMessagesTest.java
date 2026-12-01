package fr.xephi.authme.proxy;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
            Arguments.of("null uuid", "Jeb_", 0L, null, "abc123", "", "abc123"));
    }

    @Test
    void shouldEncodeProxyStarted() {
        byte[] payload = ProxyMessages.proxyStarted("bungee-1");

        ByteArrayDataInput input = ByteStreams.newDataInput(payload);
        assertEquals("proxy.started", input.readUTF());
        assertEquals("bungee-1", input.readUTF());
        assertNotNull(payload);
    }

    @Test
    void shouldRejectMissingHmacWhenBuildingPerformLogin() {
        String type = ProxyMessageType.PERFORM_LOGIN.id();
        assertThrows(IllegalArgumentException.class,
            () -> ProxyMessages.performLogin(type, "Notch", 1234L, null, null));
        assertThrows(IllegalArgumentException.class,
            () -> ProxyMessages.performLogin(type, "Notch", 1234L, null, ""));
        assertThrows(IllegalArgumentException.class,
            () -> ProxyMessages.performLogin(type, "Notch", 1234L, null, "   "));
    }

    @Test
    void shouldRejectEmptyPlayerNameWhenBuildingPerformLogin() {
        String type = ProxyMessageType.PERFORM_LOGIN.id();
        assertThrows(IllegalArgumentException.class,
            () -> ProxyMessages.performLogin(type, "", 1234L, null, "abc123"));
        assertThrows(IllegalArgumentException.class,
            () -> ProxyMessages.performLogin(type, "  ", 1234L, null, "abc123"));
        assertThrows(IllegalArgumentException.class,
            () -> ProxyMessages.performLogin(type, null, 1234L, null, "abc123"));
    }

    @Test
    void shouldRejectBlankProxyIdentity() {
        assertThrows(IllegalArgumentException.class, () -> ProxyMessages.proxyStarted(null));
        assertThrows(IllegalArgumentException.class, () -> ProxyMessages.proxyStarted(""));
    }

    @Test
    void shouldRejectBlankFieldsWhenParsingPerformLogin() {
        assertThrows(IllegalArgumentException.class, () -> ProxyMessages.parsePerformLogin(
            payloadWithFields("Notch", "")));
        assertThrows(IllegalArgumentException.class, () -> ProxyMessages.parsePerformLogin(
            payloadWithFields("", "abc123")));
    }

    @Test
    void shouldRejectMalformedPayload() {
        assertThrows(IllegalArgumentException.class, () -> ProxyMessages.parsePerformLogin(new byte[0]));
    }

    @Test
    void shouldRejectMalformedPremiumUuidWithContext() {
        ByteArrayDataOutput output = ByteStreams.newDataOutput();
        output.writeUTF(ProxyMessageType.PERFORM_LOGIN.id());
        output.writeUTF("Notch");
        output.writeLong(1234L);
        output.writeUTF("not-a-uuid");
        output.writeUTF("abc123");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
            () -> ProxyMessages.parsePerformLogin(output.toByteArray()));
        assertTrue(exception.getMessage().contains("invalid premium UUID"));
    }

    private static byte[] payloadWithFields(String name, String hmac) {
        ByteArrayDataOutput output = ByteStreams.newDataOutput();
        output.writeUTF(ProxyMessageType.PERFORM_LOGIN.id());
        output.writeUTF(name);
        output.writeLong(1234L);
        output.writeUTF("");
        output.writeUTF(hmac);
        return output.toByteArray();
    }
}
