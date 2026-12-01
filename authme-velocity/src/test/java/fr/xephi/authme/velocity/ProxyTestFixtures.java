package fr.xephi.authme.velocity;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import fr.xephi.authme.proxy.ProxyMessageSecurity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Helpers shared by the velocity proxy tests. */
final class ProxyTestFixtures {

    private ProxyTestFixtures() {
    }

    static byte[] message(String typeId, String playerName) {
        ByteArrayDataOutput output = ByteStreams.newDataOutput();
        output.writeUTF(typeId);
        output.writeUTF(playerName);
        return output.toByteArray();
    }

    /** A packet whose second modified-UTF field is invalid, to exercise malformed-packet handling. */
    static byte[] invalidUtfPayload() {
        ByteArrayDataOutput output = ByteStreams.newDataOutput();
        output.writeUTF("login");
        output.write(new byte[] {0, 2, (byte) 0xC3, 0x28});
        return output.toByteArray();
    }

    static void assertPerformLogin(byte[] payload, String playerName, String sharedSecret, UUID premiumUuid) {
        ByteArrayDataInput input = ByteStreams.newDataInput(payload);
        assertEquals("perform.login", input.readUTF());
        assertEquals(playerName, input.readUTF());
        long timestamp = input.readLong();
        assertEquals(premiumUuid == null ? "" : premiumUuid.toString(), input.readUTF());
        assertEquals(ProxyMessageSecurity.computeHmac(sharedSecret, playerName, timestamp, premiumUuid), input.readUTF());
        assertTrue(Math.abs(System.currentTimeMillis() - timestamp) < 5000L, "timestamp should be recent");
    }

    static VelocityProxyConfiguration configuration(boolean autoLogin, boolean keepOfflineUuid) {
        return configuration(autoLogin, keepOfflineUuid, Set.of("/login"));
    }

    static VelocityProxyConfiguration configuration(boolean autoLogin, boolean keepOfflineUuid, Set<String> commands) {
        return new VelocityProxyConfiguration(Set.of("lobby"), false, true,
            "Authentication required.", autoLogin, false, "", true,
            commands, true, "", "test-secret", keepOfflineUuid);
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
}
