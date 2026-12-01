package fr.xephi.authme.platform;

import fr.xephi.authme.AuthMe;
import io.papermc.paper.threadedregions.scheduler.EntityScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/** Deterministic checks that pending Paper teleports never outlive their player or the adapter. */
class TeleportFuturesCleanupTest {

    private final PaperPlatformAdapter adapter = new PaperPlatformAdapter();

    @Test
    void completionRemovesPendingTeleportWithoutCancelling() {
        Player player = player(UUID.randomUUID());
        Location location = location();
        CompletableFuture<Boolean> teleport = new CompletableFuture<>();
        given(player.teleportAsync(location)).willReturn(teleport);

        adapter.teleportPlayer(player, location);
        assertThat(adapter.pendingTeleportCount(), is(1));

        teleport.complete(true);

        assertThat(adapter.pendingTeleportCount(), is(0));
        assertThat(teleport.isCancelled(), is(false));
        verify(player).teleportAsync(location);
    }

    @Test
    void quitRemovesAndCancelsOnlyThatPlayersPendingTeleport() {
        Player quitter = player(UUID.randomUUID());
        Player online = player(UUID.randomUUID());
        Location location = location();
        CompletableFuture<Boolean> quitterTeleport = new CompletableFuture<>();
        CompletableFuture<Boolean> onlineTeleport = new CompletableFuture<>();
        given(quitter.teleportAsync(location)).willReturn(quitterTeleport);
        given(online.teleportAsync(location)).willReturn(onlineTeleport);
        adapter.teleportPlayer(quitter, location);
        adapter.teleportPlayer(online, location);
        assertThat(adapter.pendingTeleportCount(), is(2));

        adapter.onPlayerQuit(quitter);

        assertThat(adapter.pendingTeleportCount(), is(1));
        assertThat(quitterTeleport.isCancelled(), is(true));
        assertThat(onlineTeleport.isCancelled(), is(false));
    }

    @Test
    void shutdownClearsEverythingAndIsIdempotent() {
        CompletableFuture<Boolean> first = new CompletableFuture<>();
        CompletableFuture<Boolean> second = new CompletableFuture<>();
        Player one = player(UUID.randomUUID());
        Player two = player(UUID.randomUUID());
        Location location = location();
        given(one.teleportAsync(location)).willReturn(first);
        given(two.teleportAsync(location)).willReturn(second);
        adapter.teleportPlayer(one, location);
        adapter.teleportPlayer(two, location);
        assertThat(adapter.pendingTeleportCount(), is(2));

        adapter.shutdown();
        adapter.shutdown();

        assertThat(adapter.pendingTeleportCount(), is(0));
        assertThat(first.isCancelled(), is(true));
        assertThat(second.isCancelled(), is(true));
    }

    @Test
    void chainedTeleportStillRunsAfterSuccessfulPredecessor() {
        Player player = player(UUID.randomUUID());
        Location first = location();
        Location second = location();
        CompletableFuture<Boolean> firstTeleport = new CompletableFuture<>();
        CompletableFuture<Boolean> secondTeleport = new CompletableFuture<>();
        given(player.teleportAsync(first)).willReturn(firstTeleport);
        given(player.teleportAsync(second)).willReturn(secondTeleport);

        try (MockedStatic<JavaPlugin> javaPluginMock =
                 mockStatic(JavaPlugin.class, withSettings().mockMaker(MockMakers.INLINE))) {
            javaPluginMock.when(() -> JavaPlugin.getPlugin(AuthMe.class)).thenReturn(null);
            adapter.teleportPlayer(player, first);
            adapter.teleportPlayer(player, second);
            verify(player, never()).teleportAsync(second);

            firstTeleport.complete(true);

            verify(player).teleportAsync(second);
            secondTeleport.complete(true);
            assertThat(adapter.pendingTeleportCount(), is(0));
            assertThat(secondTeleport.isCancelled(), is(false));
        }
    }

    private static Player player(UUID uuid) {
        Player player = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        given(player.getUniqueId()).willReturn(uuid);
        EntityScheduler scheduler = mock(EntityScheduler.class, withSettings().mockMaker(MockMakers.INLINE));
        given(player.getScheduler()).willReturn(scheduler);
        given(scheduler.run(isNull(), any(), any())).willAnswer(invocation -> {
            Consumer<ScheduledTask> task = invocation.getArgument(1);
            task.accept(mock(ScheduledTask.class, withSettings().mockMaker(MockMakers.INLINE)));
            return mock(ScheduledTask.class, withSettings().mockMaker(MockMakers.INLINE));
        });
        return player;
    }

    private static Location location() {
        return mock(Location.class, withSettings().mockMaker(MockMakers.INLINE));
    }
}
