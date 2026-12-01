package fr.xephi.authme.listener;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.limbo.EnderPearlRestoreData;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.permission.PlayerStatePermission;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.Event;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static com.google.common.collect.Sets.newHashSet;
import static fr.xephi.authme.listener.EventCancelVerifier.withServiceMock;
import static fr.xephi.authme.listener.TestPlayerUtils.createInetAddress;
import static fr.xephi.authme.listener.TestPlayerUtils.mockInline;
import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToScheduleSyncDelayedTaskWithEntityAndDelay;
import static fr.xephi.authme.listener.TestPlayerUtils.inlineSpy;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/**
 * Test for {@link PlayerListener}.
 */
@ExtendWith(MockitoExtension.class)
class PlayerListenerTest extends PlayerListenerMocks {

    private static final String TEST_PLAYER_NAME = "someone";
    private static final UUID TEST_PLAYER_UUID = UUID.fromString("753493c9-33ba-4a4a-bf61-1bce9d3c9a71");
    private static final Field EVENT_CALLED_FIELD = spawnLocationEventCalledField();

    private static Field spawnLocationEventCalledField() {
        try {
            Field field = SpawnLocationTracker.class.getDeclaredField("eventCalled");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @AfterEach
    void resetSpawnLocationTracker() throws ReflectiveOperationException {
        EVENT_CALLED_FIELD.setBoolean(null, false);
    }

    /**
     * #831: If a player is kicked because of "logged in from another location", the kick
     * should be CANCELED when single session is enabled.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("kickCases")
    void shouldHandleKick(String description, boolean forceSingleSession, String reason,
                          boolean stubKickReason, boolean expectedCancelled) {
        given(settings.getProperty(RestrictionSettings.FORCE_SINGLE_SESSION)).willReturn(forceSingleSession);
        if (stubKickReason) {
            given(chatAdapter.getKickReason(any()))
                .willAnswer(inv -> inv.getArgument(0, PlayerKickEvent.class).getReason());
        }
        Player player = mockInline(Player.class);
        PlayerKickEvent event = new PlayerKickEvent(player, reason, "");

        listener.onPlayerKick(event);

        assertThat(event.isCancelled(), equalTo(expectedCancelled));
        verifyNoInteractions(player, management);
    }

    private static Stream<Arguments> kickCases() {
        return Stream.of(
            Arguments.of("cancel duplicate login", true, "You logged in from another location", true, true),
            Arguments.of("single session disabled", false, "You logged in from another location", false, false),
            Arguments.of("ordinary kick", true, "No longer desired here!", true, false));
    }

    @Test
    void shouldHandleSimpleCancelableEvents() {
        withServiceMock(listenerService)
            .check(listener::onPlayerShear, PlayerShearEntityEvent.class)
            .check(listener::onPlayerFish, PlayerFishEvent.class)
            .check(listener::onPlayerBedEnter, PlayerBedEnterEvent.class)
            .check(listener::onPlayerDropItem, PlayerDropItemEvent.class)
            .check(listener::onPlayerHitPlayerEvent, EntityDamageByEntityEvent.class)
            .check(listener::onPlayerConsumeItem, PlayerItemConsumeEvent.class)
            .check(listener::onPlayerInteract, PlayerInteractEvent.class)
            .check(listener::onPlayerInteractEntity, PlayerInteractEntityEvent.class)
            .check(listener::onPlayerHeldItem, PlayerItemHeldEvent.class)
            .check(listener::onPlayerPortal, PlayerPortalEvent.class)
            .check(listener::onPlayerEditBook, PlayerEditBookEvent.class)
            .check(listener::onPlayerInteractAtEntity, PlayerInteractAtEntityEvent.class);
    }

    @Test
    void shouldCancelEnderPearlTeleportOfUnauthenticatedPlayer() {
        PlayerTeleportEvent event = mockInline(PlayerTeleportEvent.class);
        given(event.getCause()).willReturn(PlayerTeleportEvent.TeleportCause.ENDER_PEARL);
        given(listenerService.shouldCancelEvent(event)).willReturn(true);

        listener.onPlayerTeleport(event);

        verify(event).setCancelled(true);
    }

    @Test
    void shouldNotCancelPluginTeleport() {
        PlayerTeleportEvent event = mockInline(PlayerTeleportEvent.class);
        given(event.getCause()).willReturn(PlayerTeleportEvent.TeleportCause.PLUGIN);

        listener.onPlayerTeleport(event);

        verify(event, never()).setCancelled(anyBoolean());
        verifyNoInteractions(listenerService);
    }

    @Test
    void shouldAllowEssentialsMotd() {
        given(settings.getProperty(HooksSettings.USE_ESSENTIALS_MOTD)).willReturn(true);
        PlayerCommandPreprocessEvent event = mockCommandEvent("/MOTD");

        listener.onPlayerCommandPreprocess(event);

        verify(event, only()).getMessage();
        verifyNoInteractions(listenerService, messages);
    }

    @Test
    void shouldNotStopAllowedCommand() {
        given(settings.getProperty(HooksSettings.USE_ESSENTIALS_MOTD)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.ALLOW_COMMANDS)).willReturn(newHashSet("/plugins", "/mail", "/msg"));
        PlayerCommandPreprocessEvent event = mockCommandEvent("/Mail send test Test");

        listener.onPlayerCommandPreprocess(event);

        verify(event, only()).getMessage();
        verifyNoInteractions(listenerService, messages);
    }

    @Test
    void shouldNotCancelEventForAuthenticatedPlayer() {
        given(settings.getProperty(HooksSettings.USE_ESSENTIALS_MOTD)).willReturn(false);
        given(settings.getProperty(RestrictionSettings.ALLOW_COMMANDS)).willReturn(Collections.emptySet());
        Player player = playerWithMockedServer();
        // PlayerCommandPreprocessEvent#getPlayer is final, so create a spy instead of a mock
        PlayerCommandPreprocessEvent event = inlineSpy(new PlayerCommandPreprocessEvent(player, "/hub"));
        given(listenerService.shouldCancelEvent(player)).willReturn(false);
        given(quickCommandsProtectionManager.isAllowed(player.getName())).willReturn(true);

        listener.onPlayerCommandPreprocess(event);

        verify(event).getMessage();
        verify(event, atLeast(0)).getPlayer();
        verifyNoMoreInteractions(event);
        verify(listenerService).shouldCancelEvent(player);
        verifyNoInteractions(messages);
    }

    @Test
    void shouldCancelCommandEvent() {
        given(settings.getProperty(HooksSettings.USE_ESSENTIALS_MOTD)).willReturn(false);
        given(settings.getProperty(RestrictionSettings.ALLOW_COMMANDS)).willReturn(newHashSet("/spawn", "/help"));
        Player player = playerWithMockedServer();
        PlayerCommandPreprocessEvent event = inlineSpy(new PlayerCommandPreprocessEvent(player, "/hub"));
        given(listenerService.shouldCancelEvent(player)).willReturn(true);
        given(quickCommandsProtectionManager.isAllowed(player.getName())).willReturn(true);

        listener.onPlayerCommandPreprocess(event);

        verify(listenerService).shouldCancelEvent(player);
        verify(event).setCancelled(true);
        verify(messages).send(player, MessageKey.DENIED_COMMAND);
    }

    @Test
    void shouldCancelFastCommandEvent() {
        given(settings.getProperty(HooksSettings.USE_ESSENTIALS_MOTD)).willReturn(false);
        given(settings.getProperty(RestrictionSettings.ALLOW_COMMANDS)).willReturn(newHashSet("/spawn", "/help"));
        Player player = playerWithMockedServer();
        PlayerCommandPreprocessEvent event = inlineSpy(new PlayerCommandPreprocessEvent(player, "/hub"));
        given(quickCommandsProtectionManager.isAllowed(player.getName())).willReturn(false);

        listener.onPlayerCommandPreprocess(event);

        verify(event).setCancelled(true);
        verify(player).kickPlayer(messages.retrieveSingle(player, MessageKey.QUICK_COMMAND_PROTECTION_KICK));
    }

    @Test
    void shouldAllowChat() {
        given(settings.getProperty(RestrictionSettings.ALLOW_CHAT)).willReturn(true);
        AsyncPlayerChatEvent event = mockInline(AsyncPlayerChatEvent.class);

        listener.onPlayerChat(event);

        verifyNoInteractions(event, listenerService, messages);
    }

    @Test
    void shouldCancelChatForUnauthedPlayer() {
        given(settings.getProperty(RestrictionSettings.ALLOW_CHAT)).willReturn(false);
        AsyncPlayerChatEvent event = newAsyncChatEvent();
        given(listenerService.shouldCancelEvent(event.getPlayer())).willReturn(true);
        given(permissionsManager.hasPermission(event.getPlayer(), PlayerStatePermission.ALLOW_CHAT_BEFORE_LOGIN)).willReturn(false);

        listener.onPlayerChat(event);

        verify(listenerService).shouldCancelEvent(event.getPlayer());
        verify(permissionsManager).hasPermission(event.getPlayer(), PlayerStatePermission.ALLOW_CHAT_BEFORE_LOGIN);
        verify(event).setCancelled(true);
        verify(messages).send(event.getPlayer(), MessageKey.DENIED_CHAT);
    }

    @Test
    void shouldSendChatToEveryone() {
        given(settings.getProperty(RestrictionSettings.ALLOW_CHAT)).willReturn(false);
        AsyncPlayerChatEvent event = newAsyncChatEvent();
        given(listenerService.shouldCancelEvent(event.getPlayer())).willReturn(false);
        given(settings.getProperty(RestrictionSettings.HIDE_CHAT)).willReturn(false);

        listener.onPlayerChat(event);

        verify(listenerService).shouldCancelEvent(event.getPlayer());
        verify(event, atLeast(0)).getPlayer();
        verifyNoMoreInteractions(event);
        verifyNoInteractions(messages);
    }

    @Test
    void shouldHideChatFromUnauthed() {
        given(settings.getProperty(RestrictionSettings.ALLOW_CHAT)).willReturn(false);
        AsyncPlayerChatEvent event = newAsyncChatEvent();
        given(listenerService.shouldCancelEvent(event.getPlayer())).willReturn(false);
        given(settings.getProperty(RestrictionSettings.HIDE_CHAT)).willReturn(true);
        List<Player> recipients = new ArrayList<>(event.getRecipients());
        given(listenerService.shouldCancelEvent(recipients.get(0))).willReturn(true);

        listener.onPlayerChat(event);

        verify(listenerService).shouldCancelEvent(event.getPlayer());
        // message sender + 3 recipients = 4
        verify(listenerService, times(4)).shouldCancelEvent(any(Player.class));
        verify(event, never()).setCancelled(anyBoolean());
        assertThat(event.getRecipients(), containsInAnyOrder(recipients.get(1), recipients.get(2)));
    }

    @Test
    void shouldCancelChatEventForNoRemainingRecipients() {
        given(settings.getProperty(RestrictionSettings.ALLOW_CHAT)).willReturn(false);
        AsyncPlayerChatEvent event = newAsyncChatEvent();
        given(listenerService.shouldCancelEvent(any(Player.class))).willReturn(true);
        given(listenerService.shouldCancelEvent(event.getPlayer())).willReturn(false);
        given(settings.getProperty(RestrictionSettings.HIDE_CHAT)).willReturn(true);

        listener.onPlayerChat(event);

        verify(listenerService).shouldCancelEvent(event.getPlayer());
        // message sender + 3 recipients = 4
        verify(listenerService, times(4)).shouldCancelEvent(any(Player.class));
        verify(event).setCancelled(true);
        assertThat(event.getRecipients(), empty());
    }

    @Test
    void shouldAllowChatForBypassPermission() {
        given(settings.getProperty(RestrictionSettings.ALLOW_CHAT)).willReturn(false);
        AsyncPlayerChatEvent event = newAsyncChatEvent();
        given(listenerService.shouldCancelEvent(event.getPlayer())).willReturn(true);
        given(permissionsManager.hasPermission(event.getPlayer(), PlayerStatePermission.ALLOW_CHAT_BEFORE_LOGIN)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.HIDE_CHAT)).willReturn(false);

        listener.onPlayerChat(event);

        assertThat(event.isCancelled(), equalTo(false));
        verify(listenerService).shouldCancelEvent(event.getPlayer());
        verify(permissionsManager).hasPermission(event.getPlayer(), PlayerStatePermission.ALLOW_CHAT_BEFORE_LOGIN);
        assertThat(event.getRecipients(), hasSize(3));
    }

    @Test
    void shouldAllowUnlimitedMovement() {
        given(settings.getProperty(RestrictionSettings.ALLOW_UNAUTHED_MOVEMENT)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.ALLOWED_MOVEMENT_RADIUS)).willReturn(0);
        Player player = mockInline(Player.class);
        Location location = mockInline(Location.class);
        PlayerMoveEvent event = inlineSpy(new PlayerMoveEvent(player, location, location));

        listener.onPlayerMove(event);

        verifyNoInteractions(event);
    }

    @Test
    void shouldAllowFalling() {
        given(settings.getProperty(RestrictionSettings.ALLOW_UNAUTHED_MOVEMENT)).willReturn(false);
        Player player = mockInline(Player.class);
        Location from = new Location(null, 100, 90, 200);
        Location to = new Location(null, 100, 88, 200);
        PlayerMoveEvent event = inlineSpy(new PlayerMoveEvent(player, from, to));

        listener.onPlayerMove(event);

        verifyNoModifyingCalls(event);
    }

    @Test
    void shouldAllowMovementForAuthedPlayer() {
        given(settings.getProperty(RestrictionSettings.ALLOW_UNAUTHED_MOVEMENT)).willReturn(false);
        Player player = mockInline(Player.class);
        Location from = new Location(null, 100, 90, 200);
        Location to = new Location(null, 99, 90, 200);
        PlayerMoveEvent event = inlineSpy(new PlayerMoveEvent(player, from, to));
        given(listenerService.shouldCancelEvent(player)).willReturn(false);

        listener.onPlayerMove(event);

        verify(listenerService).shouldCancelEvent(player);
        verifyNoModifyingCalls(event);
    }

    @Test
    void shouldCancelEventForDisabledUnauthedMovement() {
        given(settings.getProperty(RestrictionSettings.ALLOW_UNAUTHED_MOVEMENT)).willReturn(false);
        Player player = mockInline(Player.class);
        World world = mockInline(World.class);
        Location from = new Location(world, 200, 70, 200);
        Location to = new Location(world, 199, 70, 199);
        PlayerMoveEvent event = inlineSpy(new PlayerMoveEvent(player, from, to));
        given(listenerService.shouldCancelEvent(player)).willReturn(true);

        listener.onPlayerMove(event);

        verify(listenerService).shouldCancelEvent(player);
        verify(event).setTo(from);
    }

    @Test
    void shouldTeleportPlayerInDifferentWorldToSpawn() {
        given(settings.getProperty(RestrictionSettings.ALLOW_UNAUTHED_MOVEMENT)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.ALLOWED_MOVEMENT_RADIUS)).willReturn(20);
        World playerWorld = mockInline(World.class);
        Player player = mockInline(Player.class);
        given(player.getWorld()).willReturn(playerWorld);
        Location from = new Location(null, 200, 70, 200);
        Location to = new Location(null, 199, 70, 199);
        PlayerMoveEvent event = inlineSpy(new PlayerMoveEvent(player, from, to));
        given(listenerService.shouldCancelEvent(player)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(false);
        World world = mockInline(World.class);
        Location spawn = new Location(world, 0, 90, 0);
        given(spawnLoader.getSpawnLocation(playerWorld)).willReturn(spawn);

        listener.onPlayerMove(event);

        verify(listenerService).shouldCancelEvent(player);
        verify(teleportAdapter).teleportPlayer(player, spawn);
        verify(spawnLoader).getSpawnLocation(playerWorld);
        verifyNoModifyingCalls(event);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("movementRadiusCases")
    void shouldEnforceMovementRadius(String description, boolean withinRadius) {
        given(settings.getProperty(RestrictionSettings.ALLOW_UNAUTHED_MOVEMENT)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.ALLOWED_MOVEMENT_RADIUS)).willReturn(12);
        World world = mockInline(World.class);
        Player player = mockInline(Player.class);
        given(player.getWorld()).willReturn(world);
        Location from = new Location(world, 200, 70, 200);
        Location to = new Location(world, 199, 69, 201);
        PlayerMoveEvent event = inlineSpy(new PlayerMoveEvent(player, from, to));
        given(player.getLocation()).willReturn(from);
        given(listenerService.shouldCancelEvent(player)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(false);
        // Distance from the spawn: sqrt(10^2 + 2^2 + 4^2) = 11 (allowed), sqrt(15^2 + 2^2 + 4^2) = 16 (rejected)
        Location spawn = new Location(world, withinRadius ? 190 : 185, 72, 204);
        given(spawnLoader.getSpawnLocation(world)).willReturn(spawn);

        listener.onPlayerMove(event);

        verify(listenerService).shouldCancelEvent(player);
        if (withinRadius) {
            verify(player, never()).teleport(any(Location.class));
        } else {
            verify(teleportAdapter).teleportPlayer(player, spawn);
        }
        verify(spawnLoader).getSpawnLocation(world);
        verifyNoModifyingCalls(event);
    }

    @Test
    void shouldReuseSettingsSnapshotAndSpawnAcrossMoves() {
        given(settings.getProperty(RestrictionSettings.ALLOW_UNAUTHED_MOVEMENT)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.ALLOWED_MOVEMENT_RADIUS)).willReturn(20);
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(false);
        World world = mockInline(World.class);
        Player player = mockInline(Player.class);
        given(player.getWorld()).willReturn(world);
        Location from = new Location(world, 200, 70, 200);
        Location to = new Location(world, 199, 70, 199);
        PlayerMoveEvent first = inlineSpy(new PlayerMoveEvent(player, from, to));
        PlayerMoveEvent second = inlineSpy(new PlayerMoveEvent(player, from, to));
        given(player.getLocation()).willReturn(from);
        given(listenerService.shouldCancelEvent(player)).willReturn(true);
        given(spawnLoader.getSpawnLocation(world)).willReturn(from);

        listener.onPlayerMove(first);
        listener.onPlayerMove(second);

        verify(settings, times(1)).getProperty(RestrictionSettings.ALLOW_UNAUTHED_MOVEMENT);
        verify(settings, times(1)).getProperty(RestrictionSettings.ALLOWED_MOVEMENT_RADIUS);
        verify(settings, times(1)).getProperty(RestrictionSettings.NO_TELEPORT);
        verify(spawnLoader, times(1)).getSpawnLocation(world);
    }

    @Test
    void shouldEvaluateQuitCancellationOnce() {
        Player player = mockInline(Player.class);
        mockLeaveMessagesDisabled();
        given(listenerService.shouldCancelEvent(player)).willReturn(true);
        PlayerQuitEvent event = new PlayerQuitEvent(player, "quit");

        listener.onPlayerQuit(event);

        verify(listenerService, times(1)).shouldCancelEvent(player);
    }

    private static Stream<Arguments> movementRadiusCases() {
        return Stream.of(
            Arguments.of("movement within radius", true),
            Arguments.of("movement outside radius", false));
    }

    @Test
    void shouldIgnorePlayerRespawnForAuthenticatedPlayer() {
        Player player = mockInline(Player.class);
        Location respawnLocation = mockInline(Location.class);
        PlayerRespawnEvent event = inlineSpy(new PlayerRespawnEvent(player, respawnLocation, false));
        given(listenerService.shouldCancelEvent(event)).willReturn(false);

        listener.onPlayerRespawn(event);

        verifyNoInteractions(spawnLoader, bukkitService);
        verify(event, never()).setRespawnLocation(any());
    }

    @Test
    void shouldSkipTeleportOnRespawnWithNoTeleportButStillScheduleRestrictions() {
        Player player = mockInline(Player.class);
        Location respawnLocation = mockInline(Location.class);
        PlayerRespawnEvent event = inlineSpy(new PlayerRespawnEvent(player, respawnLocation, false));
        given(listenerService.shouldCancelEvent(event)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(true);

        listener.onPlayerRespawn(event);

        verifyNoInteractions(spawnLoader);
        verify(event, never()).setRespawnLocation(any());
        verify(bukkitService).runTaskLater(eq(player), any(Runnable.class), eq(1L));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("respawnLocations")
    void shouldApplyRespawnLocation(String description, Location respawnLocation, boolean expectLocationChange) {
        Player player = mockInline(Player.class);
        Location originalLocation = mockInline(Location.class);
        PlayerRespawnEvent event = inlineSpy(new PlayerRespawnEvent(player, originalLocation, false));
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(false);
        given(listenerService.shouldCancelEvent(event)).willReturn(true);
        given(spawnLoader.getPlayerRespawnLocationOrSpawn(player)).willReturn(respawnLocation);

        listener.onPlayerRespawn(event);

        verify(spawnLoader).getPlayerRespawnLocationOrSpawn(player);
        if (expectLocationChange) {
            verify(event).setRespawnLocation(respawnLocation);
        } else {
            verify(event, never()).setRespawnLocation(any());
        }
        verify(bukkitService).runTaskLater(eq(player), any(Runnable.class), eq(1L));
    }

    /** Location only weakly references its world, so keep a strong reference for the test's lifetime. */
    private static final World LOADED_WORLD = mockInline(World.class);

    private static Stream<Arguments> respawnLocations() {
        return Stream.of(
            Arguments.of("spawn with loaded world", new Location(LOADED_WORLD, 0, 90, 0), true),
            Arguments.of("spawn with unloaded world", new Location(null, 0, 90, 0), false),
            Arguments.of("no spawn location", null, false));
    }

    @Test
    void shouldHandlePlayerJoining() {
        Player player = mockInline(Player.class);
        PlayerJoinEvent event = new PlayerJoinEvent(player, "join message");

        listener.onPlayerJoin(event);

        verify(teleportationService).teleportNewPlayerToFirstSpawn(player);
        verify(management).performJoin(player);
    }

    @Test
    void shouldClearPreloadedStatusAfterFirstSpawnCheck() {
        Player player = mockInline(Player.class);
        given(player.getName()).willReturn("Bobby");
        PlayerJoinEvent event = new PlayerJoinEvent(player, "join message");

        listener.onPlayerJoin(event);

        InOrder inOrder = inOrder(teleportationService);
        inOrder.verify(teleportationService).teleportNewPlayerToFirstSpawn(player);
        inOrder.verify(teleportationService).clearPreloadedAuthStatus("Bobby");
    }

    @Test
    void shouldDiscardCachedAuthenticationOnJoin() {
        Player player = mockInline(Player.class);
        given(player.getName()).willReturn("Bobby");
        PlayerJoinEvent event = new PlayerJoinEvent(player, "join message");

        listener.onPlayerJoinLowest(event);

        verify(playerCache).removePlayer("Bobby");
    }

    @ParameterizedTest(name = "unrestricted player: {0}")
    @ValueSource(booleans = {false, true})
    void shouldRevokeOperatorOnJoinUnlessPlayerIsUnrestricted(boolean unrestricted) {
        Player player = mockPlayerWithName("Bobby");
        given(validationService.isUnrestricted("Bobby")).willReturn(unrestricted);
        PlayerJoinEvent event = new PlayerJoinEvent(player, "join message");

        listener.onPlayerJoinLowest(event);

        if (unrestricted) {
            verify(limboService, never()).revokeOperatorOnJoin(player);
        } else {
            verify(limboService).revokeOperatorOnJoin(player);
        }
    }

    @Test
    void shouldPerformAllJoinVerificationsSuccessfullyPreLoginLowest() throws FailedVerificationException {
        AsyncPlayerPreLoginEvent preLoginEvent = newPreLoginEvent("12.34.56.78");
        given(validationService.isUnrestricted(TEST_PLAYER_NAME)).willReturn(false);

        listener.onAsyncPlayerPreLoginEventLowest(preLoginEvent);

        verify(validationService).isUnrestricted(TEST_PLAYER_NAME);
        verify(onJoinVerifier).checkIsValidName(TEST_PLAYER_NAME, TEST_PLAYER_UUID);
        verifyNoInteractions(dataSource);
        verifyNoModifyingCalls(preLoginEvent);
    }

    @ParameterizedTest(name = "highest priority: {0}")
    @ValueSource(booleans = {false, true})
    void shouldKickPreLoginWithUnresolvedHostname(boolean highest) {
        String name = TEST_PLAYER_NAME;

        @SuppressWarnings("ConstantConditions")
        AsyncPlayerPreLoginEvent preLoginEvent = inlineSpy(new AsyncPlayerPreLoginEvent(name, null, TEST_PLAYER_UUID));
        given(messages.retrieveSingle(name, MessageKey.KICK_UNRESOLVED_HOSTNAME)).willReturn("Unresolved hostname");

        if (highest) {
            listener.onAsyncPlayerPreLoginEventHighest(preLoginEvent);
        } else {
            listener.onAsyncPlayerPreLoginEventLowest(preLoginEvent);
        }

        verify(preLoginEvent).disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, "Unresolved hostname");
        if (highest) {
            verifyNoInteractions(onJoinVerifier, dataSource, validationService);
        } else {
            verifyNoMoreInteractions(onJoinVerifier);
        }
    }

    @Test
    void shouldPerformAllJoinVerificationsSuccessfullyPreLoginHighest() throws FailedVerificationException {
        AsyncPlayerPreLoginEvent preLoginEvent = newPreLoginEvent("12.34.56.78");
        given(validationService.isUnrestricted(TEST_PLAYER_NAME)).willReturn(false);
        PlayerAuth auth = PlayerAuth.builder().name(TEST_PLAYER_NAME).build();
        given(dataSource.getAuth(TEST_PLAYER_NAME)).willReturn(auth);

        listener.onAsyncPlayerPreLoginEventHighest(preLoginEvent);

        verify(validationService).isUnrestricted(TEST_PLAYER_NAME);
        verify(onJoinVerifier).checkNameRestrictions(eq(TEST_PLAYER_NAME), any(InetAddress.class));
        verify(onJoinVerifier).checkKickNonRegistered(true);
        verify(onJoinVerifier).checkAntibot(TEST_PLAYER_NAME, true);
        verify(onJoinVerifier).checkNameCasing(TEST_PLAYER_NAME, auth);
        verify(onJoinVerifier).checkPlayerCountry(TEST_PLAYER_NAME, "12.34.56.78", true);
        verify(playerCache).removePlayer(TEST_PLAYER_NAME);
        verifyNoModifyingCalls(preLoginEvent);
    }

    @Test
    void shouldKeepCachedLoginOnPreLoginWhenPlayerWithNameIsOnline() {
        AsyncPlayerPreLoginEvent preLoginEvent = newPreLoginEvent("12.34.56.78");
        given(validationService.isUnrestricted(TEST_PLAYER_NAME)).willReturn(false);
        given(bukkitService.getPlayerExact(TEST_PLAYER_NAME)).willReturn(mockInline(Player.class));

        listener.onAsyncPlayerPreLoginEventHighest(preLoginEvent);

        verify(playerCache, never()).removePlayer(anyString());
    }

    @Test
    void shouldAbortPreLoginHighestForFailedNameRestriction() throws FailedVerificationException {
        String name = "restrictedPlayer";
        UUID uniqueId = UUID.fromString("c60b7305-3a78-4f71-8a60-70a3f17e1c90");
        InetAddress address = createInetAddress("10.20.30.40");
        AsyncPlayerPreLoginEvent event = inlineSpy(new AsyncPlayerPreLoginEvent(name, address, uniqueId));
        given(validationService.isUnrestricted(name)).willReturn(false);
        PlayerAuth auth = PlayerAuth.builder().name(name).build();
        given(dataSource.getAuth(name)).willReturn(auth);
        FailedVerificationException exception = new FailedVerificationException(MessageKey.NOT_OWNER_ERROR);
        doThrow(exception).when(onJoinVerifier).checkNameRestrictions(eq(name), any(InetAddress.class));
        String message = "Not your account!";
        given(messages.retrieveSingle(name, exception.getReason(), exception.getArgs())).willReturn(message);

        listener.onAsyncPlayerPreLoginEventHighest(event);

        verify(onJoinVerifier).checkNameRestrictions(eq(name), any(InetAddress.class));
        verify(event).setKickMessage(message);
        verify(event).setLoginResult(AsyncPlayerPreLoginEvent.Result.KICK_OTHER);
    }

    @Test
    void shouldAbortPlayerJoinForInvalidName() throws FailedVerificationException {
        String name = "inval!dName";
        UUID uniqueId = TEST_PLAYER_UUID;
        InetAddress ip = createInetAddress("33.32.33.33");
        AsyncPlayerPreLoginEvent event = inlineSpy(new AsyncPlayerPreLoginEvent(name, ip, uniqueId));
        given(validationService.isUnrestricted(name)).willReturn(false);
        FailedVerificationException exception = new FailedVerificationException(
            MessageKey.INVALID_NAME_CHARACTERS, "[a-z]");
        doThrow(exception).when(onJoinVerifier).checkIsValidName(name, uniqueId);
        String message = "Invalid characters!";
        given(messages.retrieveSingle(name, exception.getReason(), exception.getArgs())).willReturn(message);

        listener.onAsyncPlayerPreLoginEventLowest(event);

        verify(validationService).isUnrestricted(name);
        verify(onJoinVerifier).checkIsValidName(name, uniqueId);
        // Check that we don't talk with the data source before performing checks that don't require it
        verifyNoInteractions(dataSource);
        verify(event).setKickMessage(message);
        verify(event).setLoginResult(AsyncPlayerPreLoginEvent.Result.KICK_OTHER);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("quitMessageCases")
    void shouldHandleQuitMessage(String description, boolean removeLeaveMessage,
                                 boolean removeUnloggedLeaveMessage, String expectedQuitMessage) {
        given(settings.getProperty(RegistrationSettings.REMOVE_LEAVE_MESSAGE)).willReturn(removeLeaveMessage);
        if (!removeLeaveMessage) {
            given(settings.getProperty(RegistrationSettings.REMOVE_UNLOGGED_LEAVE_MESSAGE))
                .willReturn(removeUnloggedLeaveMessage);
        }
        Player player = mockInline(Player.class);
        PlayerQuitEvent event = new PlayerQuitEvent(player, "quit message");
        given(listenerService.shouldCancelEvent(player)).willReturn(true); // player not authenticated

        listener.onPlayerQuit(event);

        if (expectedQuitMessage == null) {
            assertThat(event.getQuitMessage(), nullValue());
        } else {
            assertThat(event.getQuitMessage(), equalTo(expectedQuitMessage));
        }
        verify(management).performQuit(player);
    }

    private static Stream<Arguments> quitMessageCases() {
        return Stream.of(
            Arguments.of("remove leave message for everyone", true, false, null),
            Arguments.of("remove message for unlogged player", false, true, null),
            Arguments.of("keep quit message", false, false, "quit message"));
    }

    @ParameterizedTest(name = "has limbo player: {0}")
    @ValueSource(booleans = {true, false})
    void shouldRestoreStateOnQuit(boolean hasLimboPlayer) {
        Player player = mockInline(Player.class);
        mockLeaveMessagesDisabled();
        given(listenerService.shouldCancelEvent(player)).willReturn(true);
        given(limboService.hasLimboPlayer(player)).willReturn(hasLimboPlayer);
        PlayerQuitEvent event = new PlayerQuitEvent(player, "quit");

        listener.onPlayerQuit(event);

        if (hasLimboPlayer) {
            verify(limboService).restoreData(player);
            verify(limboService, never()).restoreSpeedSync(player);
        } else {
            verify(limboService).restorePendingOperator(player);
            verify(limboService).restoreSpeedSync(player);
            verify(limboService, never()).restoreData(player);
        }
        verify(management).performQuit(player);
    }

    @Test
    void shouldRunQuitProcessEvenIfSavingQuitStateFails() {
        Player player = mockInline(Player.class);
        EnderPearl pearl = mockInline(EnderPearl.class);
        ProjectileLaunchEvent launch = mock(ProjectileLaunchEvent.class);
        mockLeaveMessagesDisabled();
        given(listenerService.shouldCancelEvent(player)).willReturn(false);
        given(player.getUniqueId()).willReturn(TEST_PLAYER_UUID);
        given(launch.getEntity()).willReturn(pearl);
        given(pearl.getShooter()).willReturn(player);
        given(bukkitService.isOwnedByCurrentThread(pearl))
            .willThrow(new UnsupportedOperationException("cross-region access"));
        listener.onEnderPearlLaunch(launch);
        PlayerQuitEvent event = new PlayerQuitEvent(player, "quit");

        assertThrows(UnsupportedOperationException.class, () -> listener.onPlayerQuit(event));

        verify(management).performQuit(player);
    }

    @ParameterizedTest(name = "owned by current region: {0}")
    @ValueSource(booleans = {true, false})
    @SuppressWarnings("unchecked")
    void shouldSaveOnlyEnderPearlsOwnedByCurrentRegion(boolean ownedByCurrentThread) {
        Player player = mockInline(Player.class);
        EnderPearl pearl = mockInline(EnderPearl.class);
        ProjectileLaunchEvent launch = mock(ProjectileLaunchEvent.class);

        mockLeaveMessagesDisabled();
        given(listenerService.shouldCancelEvent(player)).willReturn(false);
        given(player.getUniqueId()).willReturn(TEST_PLAYER_UUID);
        given(launch.getEntity()).willReturn(pearl);
        given(pearl.getShooter()).willReturn(player);
        given(bukkitService.isOwnedByCurrentThread(pearl)).willReturn(ownedByCurrentThread);
        listener.onEnderPearlLaunch(launch);

        PlayerQuitEvent event = new PlayerQuitEvent(player, "quit");

        if (ownedByCurrentThread) {
            World pearlWorld = mockInline(World.class);
            Location pearlLocation = new Location(pearlWorld, 10.0, 65.0, -1.0);
            org.bukkit.util.Vector pearlVelocity = new org.bukkit.util.Vector(0.1, 0.2, 0.3);
            given(pearl.getUniqueId()).willReturn(UUID.nameUUIDFromBytes("quit-pearl".getBytes()));
            given(pearl.getLocation()).willReturn(pearlLocation);
            given(pearl.getVelocity()).willReturn(pearlVelocity);

            ArgumentCaptor<Collection<EnderPearlRestoreData>> captor = ArgumentCaptor.forClass(Collection.class);
            listener.onPlayerQuit(event);

            verify(limboService).saveEnderPearlsForPlayer(eq(player), captor.capture());
            Collection<EnderPearlRestoreData> pearls = captor.getValue();
            assertThat(pearls, hasSize(1));
            EnderPearlRestoreData savedPearl = pearls.iterator().next();
            assertThat(savedPearl.getLocation(), equalTo(pearlLocation));
            assertThat(savedPearl.getVelocity(), equalTo(pearlVelocity));
        } else {
            listener.onPlayerQuit(event);

            verify(pearl, never()).getLocation();
            verify(limboService, never()).saveEnderPearlsForPlayer(eq(player), any(Collection.class));
        }
        verify(management).performQuit(player);
    }

    @Test
    void shouldNotScanWorldForPearlsOnQuit() {
        Player player = mockInline(Player.class);

        mockLeaveMessagesDisabled();
        given(listenerService.shouldCancelEvent(player)).willReturn(false);

        listener.onPlayerQuit(new PlayerQuitEvent(player, "quit"));

        verify(player, never()).getWorld();
        verify(limboService, never()).saveEnderPearlsForPlayer(eq(player), any(Collection.class));
        verify(management).performQuit(player);
    }

    @Test
    void shouldSaveOnlyTheQuittingPlayersTrackedPearls() {
        Player player = mockInline(Player.class);
        Player other = mockInline(Player.class);
        EnderPearl pearl = mockInline(EnderPearl.class);
        EnderPearl otherPearl = mockInline(EnderPearl.class);
        ProjectileLaunchEvent launch = mock(ProjectileLaunchEvent.class);
        ProjectileLaunchEvent otherLaunch = mock(ProjectileLaunchEvent.class);

        mockLeaveMessagesDisabled();
        given(listenerService.shouldCancelEvent(player)).willReturn(false);
        given(player.getUniqueId()).willReturn(TEST_PLAYER_UUID);
        given(other.getUniqueId()).willReturn(UUID.randomUUID());
        given(launch.getEntity()).willReturn(pearl);
        given(otherLaunch.getEntity()).willReturn(otherPearl);
        given(pearl.getShooter()).willReturn(player);
        given(otherPearl.getShooter()).willReturn(other);
        given(bukkitService.isOwnedByCurrentThread(any(Entity.class))).willReturn(true);
        UUID pearlId = UUID.nameUUIDFromBytes("my-pearl".getBytes());
        given(pearl.getUniqueId()).willReturn(pearlId);

        listener.onEnderPearlLaunch(launch);
        listener.onEnderPearlLaunch(otherLaunch);
        listener.onPlayerQuit(new PlayerQuitEvent(player, "quit"));

        ArgumentCaptor<Collection<EnderPearlRestoreData>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(limboService).saveEnderPearlsForPlayer(eq(player), captor.capture());
        Collection<EnderPearlRestoreData> saved = captor.getValue();
        assertThat(saved, hasSize(1));
        assertThat(saved.iterator().next().getUuid(), equalTo(pearlId));
        verify(otherPearl, never()).getLocation();
        verify(management).performQuit(player);
    }

    @Test
    void shouldRemoveTrackedPearlOnHitAndOnQuit() {
        Player player = mockInline(Player.class);
        EnderPearl pearl = mockInline(EnderPearl.class);
        ProjectileLaunchEvent launch = mock(ProjectileLaunchEvent.class);
        ProjectileHitEvent hit = mock(ProjectileHitEvent.class);

        mockLeaveMessagesDisabled();
        given(listenerService.shouldCancelEvent(player)).willReturn(false);
        given(player.getUniqueId()).willReturn(TEST_PLAYER_UUID);
        given(launch.getEntity()).willReturn(pearl);
        given(hit.getEntity()).willReturn(pearl);
        given(pearl.getShooter()).willReturn(player);

        listener.onEnderPearlLaunch(launch);
        listener.onEnderPearlHit(hit);
        listener.onPlayerQuit(new PlayerQuitEvent(player, "quit"));

        assertThat(listener.getTrackedShooterCount(), equalTo(0));
        verify(limboService, never()).saveEnderPearlsForPlayer(eq(player), any(Collection.class));
        verify(management).performQuit(player);
    }

    @Test
    void shouldBoundTrackedPearls() throws ReflectiveOperationException {
        Field shooterLimitField = PlayerListener.class.getDeclaredField("MAX_TRACKED_SHOOTERS");
        shooterLimitField.setAccessible(true);
        int shooterLimit = (int) shooterLimitField.get(null);
        Field pearlLimitField = PlayerListener.class.getDeclaredField("MAX_PEARLS_PER_SHOOTER");
        pearlLimitField.setAccessible(true);
        int pearlLimit = (int) pearlLimitField.get(null);

        for (int i = 0; i < shooterLimit + 10; i++) {
            Player shooter = mockInline(Player.class);
            given(shooter.getUniqueId()).willReturn(UUID.randomUUID());
            EnderPearl pearl = mockInline(EnderPearl.class);
            given(pearl.getShooter()).willReturn(shooter);
            ProjectileLaunchEvent event = mock(ProjectileLaunchEvent.class);
            given(event.getEntity()).willReturn(pearl);
            listener.onEnderPearlLaunch(event);
        }
        assertThat(listener.getTrackedShooterCount(), equalTo(shooterLimit));

        Player player = mockInline(Player.class);
        mockLeaveMessagesDisabled();
        given(listenerService.shouldCancelEvent(player)).willReturn(false);
        given(player.getUniqueId()).willReturn(TEST_PLAYER_UUID);
        given(bukkitService.isOwnedByCurrentThread(any(Entity.class))).willReturn(true);
        for (int i = 0; i < pearlLimit + 5; i++) {
            EnderPearl pearl = mockInline(EnderPearl.class);
            given(pearl.getShooter()).willReturn(player);
            // The eldest pearls are evicted by the bound and never read on quit.
            org.mockito.Mockito.lenient().when(pearl.getUniqueId()).thenReturn(UUID.randomUUID());
            ProjectileLaunchEvent event = mock(ProjectileLaunchEvent.class);
            given(event.getEntity()).willReturn(pearl);
            listener.onEnderPearlLaunch(event);
        }
        listener.onPlayerQuit(new PlayerQuitEvent(player, "quit"));

        ArgumentCaptor<Collection<EnderPearlRestoreData>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(limboService).saveEnderPearlsForPlayer(eq(player), captor.capture());
        assertThat(captor.getValue(), hasSize(pearlLimit));
    }

    @Test
    void shouldHandleInventoryClickAndDrag() {
        verifyCancellation(InventoryClickEvent.class, InventoryClickEvent::getWhoClicked,
            listener::onPlayerInventoryClick, event -> verify(event, only()).getWhoClicked());
        verifyCancellation(InventoryDragEvent.class, InventoryDragEvent::getWhoClicked,
            listener::onPlayerInventoryDrag, event -> verify(event, only()).getWhoClicked());
    }

    @ParameterizedTest(name = "sign change, shouldCancel={0}")
    @ValueSource(booleans = {true, false})
    void shouldHandleSignChange(boolean shouldCancel) {
        SignChangeEvent event = mockInline(SignChangeEvent.class);
        Player player = mockInline(Player.class);
        given(event.getPlayer()).willReturn(player);
        given(listenerService.shouldCancelEvent(player)).willReturn(shouldCancel);

        listener.onSignChange(event);

        if (shouldCancel) {
            verify(event).setCancelled(true);
        } else {
            verify(event, only()).getPlayer();
        }
    }

    /**
     * Checks that a handler cancels the event for an unauthenticated player and leaves it untouched
     * for an authenticated one. {@code verifyAllowedEvent} asserts which getter the handler used
     * on the allowed path so that no other event call goes unnoticed.
     */
    private <T extends Event & Cancellable> void verifyCancellation(Class<T> eventClass,
                                                                     Function<T, HumanEntity> playerGetter,
                                                                     Consumer<T> handler,
                                                                     Consumer<T> verifyAllowedEvent) {
        T event = mock(eventClass);
        HumanEntity unauthenticated = mockInline(Player.class);
        given(playerGetter.apply(event)).willReturn(unauthenticated);
        given(listenerService.shouldCancelEvent(unauthenticated)).willReturn(true);
        handler.accept(event);
        verify(event).setCancelled(true);

        T allowedEvent = mock(eventClass);
        HumanEntity authenticated = mockInline(Player.class);
        given(playerGetter.apply(allowedEvent)).willReturn(authenticated);
        given(listenerService.shouldCancelEvent(authenticated)).willReturn(false);
        handler.accept(allowedEvent);
        verifyAllowedEvent.accept(allowedEvent);
    }

    @ParameterizedTest(name = "shouldCancel={0}")
    @ValueSource(booleans = {false, true})
    void shouldHandleInventoryOpen(boolean shouldCancel) {
        HumanEntity player = mockInline(Player.class);
        InventoryView transaction = mockInline(InventoryView.class);
        InventoryOpenEvent event = new InventoryOpenEvent(transaction);
        given(event.getPlayer()).willReturn(player);
        given(listenerService.shouldCancelEvent(player)).willReturn(shouldCancel);
        if (shouldCancel) {
            given(settings.getProperty(RestrictionSettings.UNRESTRICTED_INVENTORIES)).willReturn(Collections.emptySet());
            setBukkitServiceToScheduleSyncDelayedTaskWithEntityAndDelay(bukkitService);
        }

        listener.onPlayerInventoryOpen(event);

        assertThat(event.isCancelled(), equalTo(shouldCancel));
        if (shouldCancel) {
            verify(player).closeInventory();
        } else {
            verifyNoInteractions(bukkitService);
        }
    }

    @Test
    void shouldCloseNonPlayerHumanEntityOnUnauthorizedInventoryOpen() {
        HumanEntity nonPlayer = mockInline(HumanEntity.class);
        InventoryView view = mockInline(InventoryView.class);
        InventoryOpenEvent event = new InventoryOpenEvent(view);
        given(event.getPlayer()).willReturn(nonPlayer);
        given(listenerService.shouldCancelEvent(nonPlayer)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.UNRESTRICTED_INVENTORIES)).willReturn(Collections.emptySet());
        setBukkitServiceToScheduleSyncDelayedTaskWithEntityAndDelay(bukkitService);

        listener.onPlayerInventoryOpen(event);

        assertThat(event.isCancelled(), equalTo(true));
        verify(bukkitService).scheduleSyncDelayedTask(eq(nonPlayer), any(Runnable.class), eq(1L));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("joinMessageCases")
    void shouldHandleJoinMessage(String description, boolean removeMessage, String customMessage,
                                 boolean delayMessage, String playerName, String displayName,
                                 String expectedJoinMessage, String expectedPutMessage) {
        Player player = mockInline(Player.class);
        if (playerName != null) {
            given(player.getName()).willReturn(playerName);
            given(player.getDisplayName()).willReturn(displayName);
        }
        PlayerJoinEvent event = new PlayerJoinEvent(player, "The player joined");
        given(settings.getProperty(RegistrationSettings.REMOVE_JOIN_MESSAGE)).willReturn(removeMessage);
        if (!removeMessage) {
            given(settings.getProperty(RegistrationSettings.CUSTOM_JOIN_MESSAGE)).willReturn(customMessage);
            given(settings.getProperty(RegistrationSettings.DELAY_JOIN_MESSAGE)).willReturn(delayMessage);
        }

        listener.onJoinMessage(event);

        if (expectedJoinMessage == null) {
            assertThat(event.getJoinMessage(), nullValue());
        } else {
            assertThat(event.getJoinMessage(), equalTo(expectedJoinMessage));
        }
        if (expectedPutMessage == null) {
            verifyNoInteractions(joinMessageService);
        } else {
            verify(joinMessageService).putMessage(playerName, expectedPutMessage);
        }
    }

    private static Stream<Arguments> joinMessageCases() {
        return Stream.of(
            Arguments.of("keep message", false, "", false, null, null, "The player joined", null),
            Arguments.of("remove message", true, null, false, null, null, null, null),
            Arguments.of("custom message", false, "Hello {PLAYERNAME} (aka {DISPLAYNAME})", false,
                "doooew", "Displ", "Hello doooew (aka Displ)", null),
            Arguments.of("delay message", false, "{PLAYERNAME} is joining us", true,
                "thename0", "(not used)", null, "thename0 is joining us"));
    }

    private void mockLeaveMessagesDisabled() {
        given(settings.getProperty(RegistrationSettings.REMOVE_LEAVE_MESSAGE)).willReturn(false);
        given(settings.getProperty(RegistrationSettings.REMOVE_UNLOGGED_LEAVE_MESSAGE)).willReturn(false);
    }

    /**
     * {@link PlayerCommandPreprocessEvent} gets the list of online players from the player's server.
     * This method creates a Player mock with all necessary mocked behavior.
     *
     * @return Player mock
     */
    private static Player playerWithMockedServer() {
        Server server = mockInline(Server.class);
        given(server.getOnlinePlayers()).willReturn(Collections.emptyList());
        Player player = mockInline(Player.class);
        given(player.getServer()).willReturn(server);
        return player;
    }

    private static AsyncPlayerPreLoginEvent newPreLoginEvent(String ip) {
        return inlineSpy(new AsyncPlayerPreLoginEvent(TEST_PLAYER_NAME, createInetAddress(ip), TEST_PLAYER_UUID));
    }

    private static PlayerCommandPreprocessEvent mockCommandEvent(String message) {
        PlayerCommandPreprocessEvent commandEvent = mockInline(PlayerCommandPreprocessEvent.class);
        given(commandEvent.getMessage()).willReturn(message);
        return commandEvent;
    }

    private static AsyncPlayerChatEvent newAsyncChatEvent() {
        Player player = mockInline(Player.class);
        List<Player> recipients = Arrays.asList(mockInline(Player.class), mockInline(Player.class), mockInline(Player.class));
        return inlineSpy(new AsyncPlayerChatEvent(true, player, "Test message", new HashSet<>(recipients)));
    }

    private static void verifyNoModifyingCalls(PlayerMoveEvent event) {
        verify(event, atLeast(0)).getPlayer();
        verify(event, atLeast(0)).getFrom();
        verify(event, atLeast(0)).getTo();
        verifyNoMoreInteractions(event);
    }

    private static void verifyNoModifyingCalls(AsyncPlayerPreLoginEvent event) {
        verify(event, atLeast(0)).getLoginResult();
        verify(event, atLeast(0)).getAddress();
        verify(event, atLeast(0)).getName();
        verify(event, atLeast(0)).getUniqueId();
        verifyNoMoreInteractions(event);
    }
}
