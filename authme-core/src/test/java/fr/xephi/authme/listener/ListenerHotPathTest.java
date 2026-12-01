package fr.xephi.authme.listener;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.listener.packetevents.TabCompletePacketListener;
import fr.xephi.authme.listener.packetevents.PremiumVerificationPacketListener;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.PendingPremiumCache;
import fr.xephi.authme.service.PremiumLoginVerifier;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import static fr.xephi.authme.listener.TestPlayerUtils.mockInline;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Regressions for the listener hot paths: no lookups for NPCs, nameless players or vanished
 * connections, and one world lookup per movement check.
 */
@ExtendWith(MockitoExtension.class)
class ListenerHotPathTest extends PlayerListenerMocks {

    @Test
    void shouldSkipValidationAndDatabaseForNpc() {
        Settings settings = mock(Settings.class);
        DataSource dataSource = mock(DataSource.class);
        PlayerCache playerCache = mock(PlayerCache.class);
        ValidationService validationService = mock(ValidationService.class);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(true);
        ListenerService service = new ListenerService(settings, dataSource, playerCache, validationService);
        Player npc = mock(Player.class);
        given(npc.getName()).willReturn("Npc");
        given(npc.hasMetadata("NPC")).willReturn(true);

        assertThat(service.shouldCancelEvent(npc), equalTo(false));

        verify(npc).hasMetadata("NPC");
        verifyNoInteractions(validationService, dataSource);
    }

    @Test
    void shouldIgnoreTabCompleteWithNamelessPlayer() {
        PlayerCache cache = mock(PlayerCache.class);
        PacketReceiveEvent event = mockInline(PacketReceiveEvent.class);
        Player player = mockInline(Player.class);
        given(event.getPacketType()).willReturn(PacketType.Play.Client.TAB_COMPLETE);
        given(event.getPlayer()).willReturn(player);

        new TabCompletePacketListener(cache).onPacketReceive(event);

        verify(event, never()).setCancelled(true);
        verifyNoInteractions(cache);
    }

    @Test
    void shouldReadSpawnWorldOnlyOncePerMovement() {
        World world = mockInline(World.class);
        Player player = mockInline(Player.class);
        Location spawn = mockInline(Location.class);
        given(player.getWorld()).willReturn(world);
        given(player.getLocation()).willReturn(new Location(world, 2, 0, 2));
        given(spawn.getWorld()).willReturn(world);
        given(spawnLoader.getSpawnLocation(player)).willReturn(spawn);
        given(listenerService.shouldCancelEvent(player)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.ALLOW_UNAUTHED_MOVEMENT)).willReturn(true);
        given(settings.getProperty(RestrictionSettings.ALLOWED_MOVEMENT_RADIUS)).willReturn(3);
        given(settings.getProperty(RestrictionSettings.NO_TELEPORT)).willReturn(false);
        PlayerMoveEvent event = new PlayerMoveEvent(player,
            new Location(world, 0, 0, 0), new Location(world, 1, 0, 0));

        listener.onPlayerMove(event);

        verify(spawn, times(1)).getWorld();
        verify(player, times(1)).getWorld();
    }

    @Test
    void shouldIgnoreLoginPacketWithVanishedAddress() {
        DataSource dataSource = mock(DataSource.class);
        PremiumLoginVerifier verifier = mock(PremiumLoginVerifier.class);
        PendingPremiumCache pendingCache = mock(PendingPremiumCache.class);
        BukkitService bukkitService = mock(BukkitService.class);
        PacketReceiveEvent event = mockInline(PacketReceiveEvent.class);
        User user = mockInline(User.class);
        given(event.getPacketType()).willReturn(PacketType.Login.Client.LOGIN_START);
        given(event.getUser()).willReturn(user);

        new PremiumVerificationPacketListener(dataSource, verifier, pendingCache, bukkitService)
            .onPacketReceive(event);

        verify(event, never()).setCancelled(true);
        verifyNoInteractions(dataSource, verifier, pendingCache, bukkitService);
    }
}
