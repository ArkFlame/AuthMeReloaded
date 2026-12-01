package fr.xephi.authme.listener.packetevents;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.PendingPremiumCache;
import fr.xephi.authme.service.PremiumLoginVerifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static fr.xephi.authme.listener.TestPlayerUtils.mockInline;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Tests that packet listeners ignore packets another plugin has already cancelled.
 */
@ExtendWith(MockitoExtension.class)
class PacketListenerCancellationTest {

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
    void shouldNotWrapCancelledInventoryPacket() {
        PacketSendEvent event = mockInline(PacketSendEvent.class);
        given(event.isCancelled()).willReturn(true);

        new InventoryPacketListener(playerCache, dataSource).onPacketSend(event);

        verify(event, never()).getPacketType();
        verify(event, never()).setCancelled(true);
        verifyNoInteractions(playerCache, dataSource);
    }

    @Test
    void shouldNotInspectCancelledTabCompletePacket() {
        PacketReceiveEvent event = mockInline(PacketReceiveEvent.class);
        given(event.isCancelled()).willReturn(true);

        new TabCompletePacketListener(playerCache).onPacketReceive(event);

        verify(event, never()).getPacketType();
        verify(event, never()).setCancelled(true);
        verifyNoInteractions(playerCache);
    }

    @Test
    void shouldNotHandleCancelledLoginStartPacket() {
        PacketReceiveEvent event = mockInline(PacketReceiveEvent.class);
        given(event.isCancelled()).willReturn(true);

        premiumListener().onPacketReceive(event);

        verify(event, never()).getPacketType();
        verify(event, never()).setCancelled(true);
        verifyNoInteractions(dataSource, loginVerifier, pendingPremiumCache, bukkitService);
    }

    @Test
    void shouldNotHandleCancelledEncryptionResponsePacket() {
        PacketReceiveEvent event = mockInline(PacketReceiveEvent.class);
        given(event.isCancelled()).willReturn(true);

        premiumListener().onPacketReceive(event);

        verify(event, never()).getPacketType();
        verify(event, never()).setCancelled(true);
        verifyNoInteractions(dataSource, loginVerifier, pendingPremiumCache, bukkitService);
    }

    private PremiumVerificationPacketListener premiumListener() {
        return new PremiumVerificationPacketListener(dataSource, loginVerifier, pendingPremiumCache, bukkitService);
    }
}
