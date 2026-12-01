package fr.xephi.authme.listener.packetevents;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.platform.PacketInterceptionAdapter;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.PendingPremiumCache;
import fr.xephi.authme.service.PremiumLoginVerifier;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.PremiumSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/**
 * Test for {@link PacketEventsService}.
 */
@ExtendWith(MockitoExtension.class)
class PacketEventsServiceTest {

    @Mock
    private Settings settings;
    @Mock
    private BukkitService bukkitService;
    @Mock
    private PlayerCache playerCache;
    @Mock
    private DataSource dataSource;
    @Mock
    private PacketInterceptionAdapter packetInterceptionAdapter;
    @Mock
    private PremiumLoginVerifier premiumLoginVerifier;
    @Mock
    private PendingPremiumCache pendingPremiumCache;
    @Mock
    private Server server;
    @Mock
    private PluginManager pluginManager;

    @BeforeAll
    static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @Test
    void shouldRegisterAndUnregisterEachListenerOnlyOnce() {
        stubSettings(true, true);
        try (MockedStatic<Bukkit> bukkit = mockBukkit()) {
            PacketEventsService service = newService();

            service.setup();
            service.setup();

            verify(packetInterceptionAdapter, times(1)).registerInventoryProtection(playerCache, dataSource);
            verify(packetInterceptionAdapter, times(1)).registerTabCompleteBlock(playerCache);

            service.disable();
            service.disable();

            verify(packetInterceptionAdapter, times(1)).unregisterInventoryProtection();
            verify(packetInterceptionAdapter, times(1)).unregisterTabCompleteBlock();
        }
    }

    @Test
    void shouldDisableSafelyWhenNoListenersWereRegistered() {
        stubSettings(false, false);
        try (MockedStatic<Bukkit> bukkit = mockBukkit()) {
            PacketEventsService service = newService();
            // No packet feature is enabled, so the constructor's setup registered nothing.

            service.disable();
            service.disable();

            verify(packetInterceptionAdapter, never()).unregisterInventoryProtection();
            verify(packetInterceptionAdapter, never()).unregisterTabCompleteBlock();
            verify(packetInterceptionAdapter, never()).unregisterPremiumVerification();
        }
    }

    @Test
    void shouldRetryRegistrationAfterFailure() {
        stubSettings(false, true);
        try (MockedStatic<Bukkit> bukkit = mockBukkit()) {
            PacketEventsService service = newService();
            // The constructor's initial setup registered the tab-complete listener; remove it first.
            service.disable();
            doThrow(new IllegalStateException("not initialized"))
                .when(packetInterceptionAdapter).registerTabCompleteBlock(playerCache);

            assertThrows(IllegalStateException.class, service::setup);
            doNothing().when(packetInterceptionAdapter).registerTabCompleteBlock(playerCache);
            assertDoesNotThrow(service::setup);

            // initial setup + failed attempt + successful retry
            verify(packetInterceptionAdapter, times(3)).registerTabCompleteBlock(playerCache);
        }
    }

    @Test
    void shouldUnregisterOnReloadWhenFeatureIsTurnedOffWithoutOnlinePlayers() {
        stubSettings(true, false);
        try (MockedStatic<Bukkit> bukkit = mockBukkit()) {
            PacketEventsService service = newService();
            given(settings.getProperty(RestrictionSettings.PROTECT_INVENTORY_BEFORE_LOGIN)).willReturn(false);

            service.reload(settings);

            verify(packetInterceptionAdapter).unregisterInventoryProtection();
        }
    }

    @Test
    void shouldNotHoldRegistrationLockDuringDatabaseRead() {
        stubSettings(true, true);
        try (MockedStatic<Bukkit> bukkit = mockBukkit()) {
            PacketEventsService service = newService();
            service.disable(); // clear the flags registered by the constructor's initial reload
            Player player = org.mockito.Mockito.mock(Player.class);
            given(player.getName()).willReturn("unauthed");
            given(bukkitService.getOnlinePlayers()).willReturn(java.util.Collections.singletonList(player));
            given(playerCache.isAuthenticated("unauthed")).willReturn(false);
            given(dataSource.isAuthAvailable("unauthed")).willAnswer(invocation -> {
                assertFalse(Thread.holdsLock(service), "DB read must not run under the registration lock");
                return true;
            });

            service.setup();

            verify(dataSource).isAuthAvailable("unauthed");
            verify(packetInterceptionAdapter).sendBlankInventoryPacket(player);
        }
    }

    @Test
    void shouldCacheEnvironmentProbesAcrossSetups() {
        stubSettings(true, true);
        try (MockedStatic<Bukkit> bukkit = mockBukkit()) {
            PacketEventsService service = newService();
            service.setup();
            service.setup();

            verify(pluginManager, times(1)).isPluginEnabled("packetevents");
            verify(packetInterceptionAdapter, times(1)).isProxyForwardingEnabled();
            verify(server, times(1)).getOnlineMode();
        }
    }

    private void stubSettings(boolean protectInventory, boolean denyTabComplete) {
        given(settings.getProperty(RestrictionSettings.PROTECT_INVENTORY_BEFORE_LOGIN)).willReturn(protectInventory);
        given(settings.getProperty(RestrictionSettings.DENY_TABCOMPLETE_BEFORE_LOGIN)).willReturn(denyTabComplete);
        given(settings.getProperty(PremiumSettings.ENABLE_PREMIUM)).willReturn(true);
        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(false);
        given(server.getOnlineMode()).willReturn(true);
        given(pluginManager.isPluginEnabled("packetevents")).willReturn(true);
    }

    private MockedStatic<Bukkit> mockBukkit() {
        MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE));
        bukkit.when(Bukkit::getServer).thenReturn(server);
        bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
        return bukkit;
    }

    private PacketEventsService newService() {
        return new PacketEventsService(settings, bukkitService, playerCache, dataSource, packetInterceptionAdapter,
            premiumLoginVerifier, pendingPremiumCache);
    }
}
