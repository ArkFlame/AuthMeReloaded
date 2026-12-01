package fr.xephi.authme.bungee;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import fr.xephi.authme.proxy.ProxyMessageSecurity;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Helpers shared by the bungee proxy tests. */
final class ProxyTestFixtures {
    private ProxyTestFixtures() {
    }
    static byte[] message(String typeId, String playerName) {
        ByteArrayDataOutput output = ByteStreams.newDataOutput();
        output.writeUTF(typeId);
        output.writeUTF(playerName);
        return output.toByteArray();
    }
    static BungeeProxyConfiguration configuration() {
        return new BungeeProxyConfiguration(Set.of("lobby"), false, true,
            Set.of("/login", "/register", "/l", "/reg", "/email", "/captcha", "/2fa", "/totp", "/log"),
            true, true, "Authentication required.", true, false, "", "", "test-secret", false);
    }
    static byte[] chunkPayload(int seq, boolean last, String csv) {
        ByteArrayDataOutput output = ByteStreams.newDataOutput();
        output.writeUTF("premium.list.chunk");
        output.writeUTF(seq + ":" + (last ? "1" : "0") + ":" + csv);
        return output.toByteArray();
    }
    static byte[] listPayload(String csv) {
        ByteArrayDataOutput output = ByteStreams.newDataOutput();
        output.writeUTF("premium.list");
        output.writeUTF(csv);
        return output.toByteArray();
    }

    /** Waits for a file written asynchronously by the bridge, without polling sleeps. */
    static void awaitFile(Path directory, String fileName, long timeoutSeconds) throws Exception {
        Path file = directory.resolve(fileName);
        try (WatchService watcher = directory.getFileSystem().newWatchService()) {
            directory.register(watcher, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            if (Files.exists(file)) {
                return;
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
            for (;;) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    break;
                }
                WatchKey key = watcher.poll(remaining, TimeUnit.NANOSECONDS);
                if (key == null) {
                    break;
                }
                boolean created = false;
                for (WatchEvent<?> event : key.pollEvents()) {
                    if (fileName.equals(event.context().toString())) {
                        created = true;
                    }
                }
                key.reset();
                if (created && Files.exists(file)) {
                    return;
                }
            }
        }
        throw new AssertionError("Timed out waiting for " + file);
    }

    /** Pins the signed perform.login payload sent to the backend auth server. */
    static void assertPerformLoginPayload(byte[] payload, String expectedPlayerName, String sharedSecret) {
        assertPerformLoginPayload(payload, expectedPlayerName, sharedSecret, null);
    }

    /** Pins the signed perform.login payload, including the verified premium UUID. */
    static void assertPerformLoginPayload(byte[] payload, String expectedPlayerName, String sharedSecret,
                                          java.util.UUID expectedUuid) {
        ByteArrayDataInput in = ByteStreams.newDataInput(payload);
        assertEquals("perform.login", in.readUTF());
        assertEquals(expectedPlayerName, in.readUTF());
        long timestamp = in.readLong();
        assertEquals(expectedUuid == null ? "" : expectedUuid.toString(), in.readUTF());
        String hmac = in.readUTF();
        assertTrue(Math.abs(System.currentTimeMillis() - timestamp) < 5000L, "timestamp should be recent");
        assertEquals(ProxyMessageSecurity.computeHmac(sharedSecret, expectedPlayerName, timestamp, expectedUuid), hmac);
    }

    /** Pins the platform name carried by the proxy.started handshake. */
    static void assertProxyStartedPayload(byte[] payload, String expectedPlatform) {
        ByteArrayDataInput in = ByteStreams.newDataInput(payload);
        assertEquals("proxy.started", in.readUTF());
        assertEquals(expectedPlatform, in.readUTF());
    }

    /** Reads a private bridge field shared by the reliability and retry tests. */
    @SuppressWarnings("unchecked")
    static <T> T state(Object bridge, String fieldName) throws Exception {
        Field field = bridge.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return (T) field.get(bridge);
    }

    /** Installs a deterministic collaborator into a private bridge field. */
    static void setField(Object bridge, String fieldName, Object value) throws Exception {
        Field field = bridge.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(bridge, value);
    }
}
