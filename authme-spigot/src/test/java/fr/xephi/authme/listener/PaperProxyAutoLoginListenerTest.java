package fr.xephi.authme.listener;

import com.destroystokyo.paper.profile.PlayerProfile;
import fr.xephi.authme.AuthMe;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.platform.PaperPlatformAdapter;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.bungeecord.BungeeReceiver;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.messaging.Messenger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockMakers;

import java.io.File;
import java.lang.reflect.Field;
import java.util.logging.Logger;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

class PaperProxyAutoLoginListenerTest {

    private static final String CHANNEL = "authme:main";

    @TempDir
    File tempFolder;

    @AfterEach
    void clearSharedLogger() {
        // initialize(null, null) also closes the writer and is available in every core version.
        ConsoleLogger.initialize(null, null);
    }

    @Test
    void shutdownKeepsSharedLoggerUntilCoreDisables() {
        Logger logger = mock(Logger.class);
        ConsoleLogger.initialize(logger, new File(tempFolder, "authme.log"));
        Fixture fixture = newFixture();

        // PluginDisableEvent runs before JavaPlugin.onDisable(); repeated shutdown must not clear the logger.
        fixture.listener.shutdown();
        fixture.listener.shutdown();
        new ConsoleLogger("test").info("AuthMe disabled!");

        verify(logger, times(1)).info("AuthMe disabled!");
        verify(fixture.messenger, times(1)).unregisterIncomingPluginChannel(fixture.plugin, CHANNEL, fixture.listener);
    }

    @Test
    void shutdownUnregistersChannelOnceAndBlocksReload() {
        Fixture fixture = newFixture();

        fixture.listener.shutdown();
        fixture.listener.shutdown();
        fixture.listener.reload(fixture.settings);

        verify(fixture.messenger, times(1)).unregisterIncomingPluginChannel(fixture.plugin, CHANNEL, fixture.listener);
        verify(fixture.messenger, times(1)).registerIncomingPluginChannel(fixture.plugin, CHANNEL, fixture.listener);
    }

    @Test
    void pluginDisableEventTriggersSingleUnregister() {
        Fixture fixture = newFixture();
        PluginDisableEvent event = mock(PluginDisableEvent.class);
        given(event.getPlugin()).willReturn(fixture.plugin);

        fixture.listener.onPluginDisable(event);
        fixture.listener.onPluginDisable(event);

        verify(fixture.messenger, times(1)).unregisterIncomingPluginChannel(fixture.plugin, CHANNEL, fixture.listener);
    }

    @Test
    void shutdownClearsPendingPaperTeleportsOnce() {
        Fixture fixture = newFixture();

        fixture.listener.shutdown();
        fixture.listener.shutdown();

        verify(fixture.teleportAdapter, times(1)).shutdown();
    }

    @Test
    void playerQuitReleasesThatPlayersPendingTeleport() {
        Fixture fixture = newFixture();
        Player player = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        PlayerQuitEvent event = mock(PlayerQuitEvent.class, withSettings().mockMaker(MockMakers.INLINE));
        given(event.getPlayer()).willReturn(player);

        fixture.listener.onPlayerQuit(event);

        verify(fixture.teleportAdapter).onPlayerQuit(player);
    }

    @Test
    void pluginDisableClearsViaVersionCache() throws ReflectiveOperationException {
        Fixture fixture = newFixture();
        Field presence = ViaVersionSupport.class.getDeclaredField("viaVersionPresent");
        presence.setAccessible(true);
        presence.setBoolean(null, true);
        PluginDisableEvent event = mock(PluginDisableEvent.class);
        given(event.getPlugin()).willReturn(fixture.plugin);

        fixture.listener.onPluginDisable(event);

        assertThat(presence.getBoolean(null), is(false));
    }

    @Test
    void rejectsConfigPhaseLoginWhenProxyNameDiffersFromConnectionProfile() {
        // given
        Fixture fixture = newFixture();
        given(fixture.bungeeReceiver.handleConfigPhasePerformLogin(any())).willReturn("alice");
        // when
        fixture.listener.onPluginMessageReceived(CHANNEL, connectionWithProfileName("Mallory"), new byte[]{1});
        // then
        verify(fixture.preJoinDialogService, never()).approvePreJoinForceLogin(any());
    }

    @Test
    void approvesConfigPhaseLoginWhenProfileNameMatchesIgnoringCase() {
        // given
        Fixture fixture = newFixture();
        given(fixture.bungeeReceiver.handleConfigPhasePerformLogin(any())).willReturn("alice");
        // when
        fixture.listener.onPluginMessageReceived(CHANNEL, connectionWithProfileName("ALICE"), new byte[]{1});
        // then
        verify(fixture.preJoinDialogService).approvePreJoinForceLogin("alice");
    }

    private static PlayerConfigurationConnection connectionWithProfileName(String name) {
        PlayerConfigurationConnection connection = mock(PlayerConfigurationConnection.class);
        PlayerProfile profile = mock(PlayerProfile.class);
        given(connection.getProfile()).willReturn(profile);
        given(profile.getName()).willReturn(name);
        return connection;
    }

    private static Fixture newFixture() {
        AuthMe plugin = mock(AuthMe.class, withSettings().mockMaker(MockMakers.INLINE));
        Server server = mock(Server.class);
        Messenger messenger = mock(Messenger.class);
        given(plugin.getServer()).willReturn(server);
        given(server.getMessenger()).willReturn(messenger);
        Settings settings = mock(Settings.class);
        given(settings.getProperty(eq(HooksSettings.BUNGEECORD))).willReturn(true);
        PaperPlatformAdapter teleportAdapter = mock(PaperPlatformAdapter.class, withSettings().mockMaker(MockMakers.INLINE));
        BungeeReceiver bungeeReceiver = mock(BungeeReceiver.class);
        PreJoinDialogService preJoinDialogService = mock(PreJoinDialogService.class);
        PaperProxyAutoLoginListener listener = new PaperProxyAutoLoginListener(
            plugin, bungeeReceiver, preJoinDialogService, teleportAdapter, settings);
        verify(messenger, times(1)).registerIncomingPluginChannel(plugin, CHANNEL, listener);
        return new Fixture(plugin, messenger, settings, teleportAdapter, bungeeReceiver, preJoinDialogService, listener);
    }

    private static final class Fixture {
        private final AuthMe plugin;
        private final Messenger messenger;
        private final Settings settings;
        private final PaperPlatformAdapter teleportAdapter;
        private final BungeeReceiver bungeeReceiver;
        private final PreJoinDialogService preJoinDialogService;
        private final PaperProxyAutoLoginListener listener;

        Fixture(AuthMe plugin, Messenger messenger, Settings settings, PaperPlatformAdapter teleportAdapter,
                BungeeReceiver bungeeReceiver, PreJoinDialogService preJoinDialogService,
                PaperProxyAutoLoginListener listener) {
            this.plugin = plugin;
            this.messenger = messenger;
            this.settings = settings;
            this.teleportAdapter = teleportAdapter;
            this.bungeeReceiver = bungeeReceiver;
            this.preJoinDialogService = preJoinDialogService;
            this.listener = listener;
        }
    }
}
