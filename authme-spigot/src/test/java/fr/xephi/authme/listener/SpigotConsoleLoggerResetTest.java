package fr.xephi.authme.listener;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.platform.TeleportAdapter;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.bungeecord.BungeeReceiver;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import org.bukkit.Server;
import org.bukkit.plugin.messaging.Messenger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;

import java.lang.reflect.Field;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/**
 * Guards that the spigot shutdown hook no longer reaches into the core logger factory reflectively:
 * {@code AuthMe.onDisable()} now clears the factory after the final disable line.
 */
class SpigotConsoleLoggerResetTest {

    @AfterEach
    void resetCoreFactory() throws Exception {
        FactoryState.clear();
    }

    @Test
    void shutdownLeavesCoreFactoryStateToCoreAndReleasesChannelOnce() throws Exception {
        Settings settings = mock(Settings.class, withSettings().mockMaker(MockMakers.INLINE));
        ConsoleLogger cachedLogger = ConsoleLoggerFactory.get(String.class);
        FactoryState.setSettings(settings);

        AuthMe plugin = mock(AuthMe.class, withSettings().mockMaker(MockMakers.INLINE));
        Server server = mock(Server.class);
        Messenger messenger = mock(Messenger.class);
        given(plugin.getServer()).willReturn(server);
        given(server.getMessenger()).willReturn(messenger);
        given(settings.getProperty(eq(HooksSettings.BUNGEECORD))).willReturn(true);
        PaperProxyAutoLoginListener listener = new PaperProxyAutoLoginListener(
            plugin, mock(BungeeReceiver.class), mock(PreJoinDialogService.class),
            mock(TeleportAdapter.class), settings);

        listener.shutdown();
        listener.shutdown();

        // Core state is untouched: the factory cache still holds its logger and settings.
        assertThat(ConsoleLoggerFactory.get(String.class), sameInstance(cachedLogger));
        assertThat(FactoryState.settings(), sameInstance(settings));
        verify(messenger, times(1)).unregisterIncomingPluginChannel(eq(plugin), eq("authme:main"), eq(listener));
    }

    /** Minimal reflection helper limited to the two core factory fields this test inspects and restores. */
    private static final class FactoryState {

        private FactoryState() {
        }

        static void setSettings(Settings settings) throws ReflectiveOperationException {
            field("settings").set(null, settings);
        }

        static Object settings() throws ReflectiveOperationException {
            return field("settings").get(null);
        }

        static void clear() throws ReflectiveOperationException {
            field("settings").set(null, null);
            @SuppressWarnings("unchecked")
            java.util.Map<String, ?> loggers = (java.util.Map<String, ?>) field("consoleLoggers").get(null);
            loggers.clear();
        }

        private static Field field(String name) throws ReflectiveOperationException {
            Field field = ConsoleLoggerFactory.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }
    }
}
