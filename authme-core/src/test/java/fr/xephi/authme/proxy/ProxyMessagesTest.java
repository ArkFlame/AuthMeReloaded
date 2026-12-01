package fr.xephi.authme.proxy;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteStreams;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Contract tests for the shared proxy wire format; the payload layout must not drift. */
class ProxyMessagesTest {

    @Test
    void shouldEncodePerformLoginWithAllFields() {
        UUID uuid = UUID.fromString("11111111-2222-3333-4444-555555555555");
        byte[] payload = ProxyMessages.performLogin(
            ProxyMessageType.PERFORM_LOGIN.id(), "Notch", 1234L, uuid, "abc123");

        ByteArrayDataInput input = ByteStreams.newDataInput(payload);
        assertEquals("perform.login", input.readUTF());
        assertEquals("Notch", input.readUTF());
        assertEquals(1234L, input.readLong());
        assertEquals(uuid.toString(), input.readUTF());
        assertEquals("abc123", input.readUTF());
    }

    @Test
    void shouldEncodeAbsentUuidAndNullHmacAsEmptyStrings() {
        byte[] payload = ProxyMessages.performLogin("perform.login", "Jeb_", 0L, null, null);

        ByteArrayDataInput input = ByteStreams.newDataInput(payload);
        assertEquals("perform.login", input.readUTF());
        assertEquals("Jeb_", input.readUTF());
        assertEquals(0L, input.readLong());
        assertEquals("", input.readUTF());
        assertEquals("", input.readUTF());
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
