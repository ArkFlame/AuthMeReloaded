package fr.xephi.authme.velocity;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import com.velocitypowered.api.util.GameProfile;
import fr.xephi.authme.proxy.ProxyMessageSecurity;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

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

    /**
     * Deterministic retry scheduler: tasks are collected instead of being run by a real executor,
     * so tests can assert that a cancelled retry is a no-op without a fixed timeout.
     */
    static final class ManualRetryScheduler {
        final List<Runnable> tasks = new ArrayList<>();
        private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);

        ManualRetryScheduler(VelocityProxyBridge bridge) {
            doAnswer(invocation -> {
                tasks.add(invocation.getArgument(0));
                return mock(ScheduledFuture.class);
            }).when(scheduler).schedule(any(Runnable.class), eq(1L), eq(TimeUnit.SECONDS));
            try {
                Field field = VelocityProxyBridge.class.getDeclaredField("retryScheduler");
                field.setAccessible(true);
                field.set(bridge, scheduler);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot install manual retry scheduler", e);
            }
        }

        void runAll() {
            for (Runnable task : tasks) {
                task.run();
            }
        }
    }

    /** Shared mocks for the offline-UUID compatibility regression tests. */
    static final class PremiumFixture {
        final ProxyServer proxyServer = mock(ProxyServer.class);
        final Logger logger = mock(Logger.class);
        final ServerConnection source = mock(ServerConnection.class);
        final RegisteredServer authServer = mock(RegisteredServer.class);
        final RegisteredServer gameServer = mock(RegisteredServer.class);
        final Player player = mock(Player.class);
        final ServerConnection currentServer = mock(ServerConnection.class);
        final VelocityProxyBridge bridge;

        PremiumFixture(boolean keepOfflineUuid) {
            given(authServer.getServerInfo()).willReturn(new ServerInfo("lobby", new InetSocketAddress("127.0.0.1", 25565)));
            given(gameServer.getServerInfo()).willReturn(new ServerInfo("survival", new InetSocketAddress("127.0.0.1", 25566)));
            given(player.getUsername()).willReturn("Alice");
            given(currentServer.getServer()).willReturn(gameServer);
            given(currentServer.sendPluginMessage(eq(VelocityProxyBridge.AUTHME_CHANNEL), any(byte[].class)))
                .willReturn(true);
            bridge = new VelocityProxyBridge(proxyServer, logger, configuration(true, keepOfflineUuid),
                new VelocityAuthenticationStore(), null);
        }

        void recordPremiumName() {
            given(source.getServer()).willReturn(authServer);
            bridge.onPluginMessage(new PluginMessageEvent(source, source,
                VelocityProxyBridge.AUTHME_CHANNEL, message("premium.set", "Alice")));
        }

        GameProfileRequestEvent profileRequest(GameProfile original) {
            GameProfileRequestEvent event = new GameProfileRequestEvent(
                mock(InboundConnection.class), original, true);
            bridge.onGameProfileRequest(event);
            return event;
        }
    }
}
