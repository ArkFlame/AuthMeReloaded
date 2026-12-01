package fr.xephi.authme.listener.packetevents;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.PendingPremiumCache;
import fr.xephi.authme.service.PremiumLoginVerifier;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.InetSocketAddress;

import static fr.xephi.authme.listener.TestPlayerUtils.mockInline;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.withSettings;

/**
 * Regression tests for cheap early exits and null guards in the PacketEvents listeners.
 */
@ExtendWith(MockitoExtension.class)
class PacketListenerRobustnessTest {

    @Mock
    private PlayerCache playerCache;
    @Mock
    private DataSource dataSource;
    @Mock
    private PremiumLoginVerifier loginVerifier;
    @Mock
    private PendingPremiumCache pendingPremiumCache;
    @Mock
    private BukkitService bukkitService;

    @Test
    void shouldSkipInventoryWrapperWhenPlayerIsGone() {
        PacketSendEvent event = mockInline(PacketSendEvent.class);
        given(event.isCancelled()).willReturn(false);
        given(event.getPlayer()).willReturn(null);

        new InventoryPacketListener(playerCache, dataSource).onPacketSend(event);

        verify(event, never()).getPacketType();
        verify(event, never()).setCancelled(true);
        verifyNoInteractions(playerCache, dataSource);
    }

    @Test
    void shouldNotProbePacketEventsApiForNullPlayer() {
        try (MockedStatic<PacketEvents> packetEvents = mockStatic(PacketEvents.class,
            withSettings().mockMaker(MockMakers.INLINE))) {
            new InventoryPacketListener(playerCache, dataSource).sendBlankInventoryPacket(null);
            packetEvents.verifyNoInteractions();
        }
    }

    @Test
    void shouldIgnoreTabCompleteWithEmptyName() {
        PacketReceiveEvent event = mockInline(PacketReceiveEvent.class);
        given(event.isCancelled()).willReturn(false);
        given(event.getPacketType()).willReturn(PacketType.Play.Client.TAB_COMPLETE);
        Player player = mock(Player.class);
        given(player.getName()).willReturn("");
        given(event.getPlayer()).willReturn(player);

        new TabCompletePacketListener(playerCache).onPacketReceive(event);

        verifyNoInteractions(playerCache);
        verify(event, never()).setCancelled(true);
    }

    @Test
    void shouldSkipLoginStartWhenUserIsGone() {
        PacketReceiveEvent event = loginStartEvent();
        given(event.getUser()).willReturn(null);

        premiumListener().onPacketReceive(event);

        verify(event, never()).setCancelled(true);
        verifyNoInteractions(dataSource, loginVerifier, pendingPremiumCache, bukkitService);
    }

    @Test
    void shouldSkipEncryptionResponseWhenUserIsGone() {
        PacketReceiveEvent event = encryptionResponseEvent();
        given(event.getUser()).willReturn(null);

        premiumListener().onPacketReceive(event);

        verify(event, never()).setCancelled(true);
        verifyNoInteractions(dataSource, loginVerifier, pendingPremiumCache, bukkitService);
    }

    @Test
    void shouldSkipEncryptionResponseWithUnresolvedAddress() {
        PacketReceiveEvent event = encryptionResponseEvent();
        User user = mockInline(User.class);
        given(user.getAddress()).willReturn(InetSocketAddress.createUnresolved("unresolved.invalid", 25565));
        given(event.getUser()).willReturn(user);

        premiumListener().onPacketReceive(event);

        verify(event, never()).setCancelled(true);
        verifyNoInteractions(loginVerifier);
    }

    private PacketReceiveEvent loginStartEvent() {
        PacketReceiveEvent event = mockInline(PacketReceiveEvent.class);
        given(event.isCancelled()).willReturn(false);
        given(event.getPacketType()).willReturn(PacketType.Login.Client.LOGIN_START);
        return event;
    }

    private PacketReceiveEvent encryptionResponseEvent() {
        PacketReceiveEvent event = mockInline(PacketReceiveEvent.class);
        given(event.isCancelled()).willReturn(false);
        given(event.getPacketType()).willReturn(PacketType.Login.Client.ENCRYPTION_RESPONSE);
        return event;
    }

    private PremiumVerificationPacketListener premiumListener() {
        return new PremiumVerificationPacketListener(dataSource, loginVerifier, pendingPremiumCache, bukkitService);
    }
}
