package fr.xephi.authme.listener;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.platform.TeleportAdapter;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.bungeecord.BungeeReceiver;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import org.bukkit.Server;
import org.bukkit.plugin.messaging.Messenger;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;

import java.lang.reflect.Field;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

/** Checks that the spigot shutdown hook clears the core logger factory's static state. */
class SpigotConsoleLoggerResetTest {

    @Test
    void shutdownClearsLoggersAndSettingsAndIsIdempotent() throws Exception {
        Field loggersField = factoryField("consoleLoggers");
        Field settingsField = factoryField("settings");
        @SuppressWarnings("unchecked")
        Map<String, ?> loggers = (Map<String, ?>) loggersField.get(null);
        ConsoleLoggerFactory.get(String.class);
        settingsField.set(null, mock(Settings.class, withSettings().mockMaker(MockMakers.INLINE)));
        assertThat(loggers.isEmpty(), is(false));

        PaperProxyAutoLoginListener listener = newListener();
        listener.shutdown();
        listener.shutdown();

        assertThat(loggers.isEmpty(), is(true));
        assertThat(settingsField.get(null), is(nullValue()));
        assertThat(ConsoleLoggerFactory.getTotalLoggers(), is(0));
    }

    private static PaperProxyAutoLoginListener newListener() {
        AuthMe plugin = mock(AuthMe.class, withSettings().mockMaker(MockMakers.INLINE));
        Server server = mock(Server.class);
        Messenger messenger = mock(Messenger.class);
        given(plugin.getServer()).willReturn(server);
        given(server.getMessenger()).willReturn(messenger);
        Settings settings = mock(Settings.class);
        given(settings.getProperty(eq(HooksSettings.BUNGEECORD))).willReturn(false);
        return new PaperProxyAutoLoginListener(
            plugin, mock(BungeeReceiver.class), mock(PreJoinDialogService.class),
            mock(TeleportAdapter.class), settings);
    }

    private static Field factoryField(String name) throws ReflectiveOperationException {
        Field field = ConsoleLoggerFactory.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
