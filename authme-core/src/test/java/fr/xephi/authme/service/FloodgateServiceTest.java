package fr.xephi.authme.service;

import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/**
 * Test for {@link FloodgateService}.
 */
class FloodgateServiceTest {

    private final Settings settings = mock(Settings.class);
    private final PluginManager pluginManager = mock(PluginManager.class);

    @Test
    void shouldReadSettingsOnceAndNotOnEveryLogin() {
        given(settings.getProperty(HooksSettings.FLOODGATE_AUTO_LOGIN)).willReturn(false);
        given(settings.getProperty(HooksSettings.FLOODGATE_AUTO_REGISTER)).willReturn(true);
        FloodgateService service = new FloodgateService(pluginManager, settings);

        verify(settings).getProperty(HooksSettings.FLOODGATE_AUTO_LOGIN);
        verify(settings).getProperty(HooksSettings.FLOODGATE_AUTO_REGISTER);
        verifyNoMoreInteractions(settings);

        assertThat(service.canAutoLogin(UUID.randomUUID()), equalTo(false));
        assertThat(service.canAutoRegister(UUID.randomUUID()), equalTo(false));

        verifyNoMoreInteractions(settings);
        verifyNoInteractions(pluginManager);
    }

    @Test
    void shouldApplyReloadedSettings() {
        given(settings.getProperty(HooksSettings.FLOODGATE_AUTO_LOGIN)).willReturn(false);
        given(settings.getProperty(HooksSettings.FLOODGATE_AUTO_REGISTER)).willReturn(false);
        FloodgateService service = new FloodgateService(pluginManager, settings);

        given(settings.getProperty(HooksSettings.FLOODGATE_AUTO_LOGIN)).willReturn(true);
        given(settings.getProperty(HooksSettings.FLOODGATE_AUTO_REGISTER)).willReturn(true);
        service.reload(settings);

        assertThat(service.canAutoRegister(UUID.randomUUID()), equalTo(false));
        // The re-enabled flags now reach the plugin availability check (exactly once).
        verify(pluginManager, times(1)).getPlugin("floodgate");
    }

    @Test
    void shouldRejectNullPlayerId() {
        given(settings.getProperty(HooksSettings.FLOODGATE_AUTO_LOGIN)).willReturn(true);
        given(settings.getProperty(HooksSettings.FLOODGATE_AUTO_REGISTER)).willReturn(true);
        FloodgateService service = new FloodgateService(pluginManager, settings);

        assertThat(service.canAutoLogin(null), equalTo(false));
        assertThat(service.canAutoRegister(null), equalTo(false));
        assertThat(service.isFloodgatePlayer(null), equalTo(false));

        verifyNoInteractions(pluginManager);
    }
}
