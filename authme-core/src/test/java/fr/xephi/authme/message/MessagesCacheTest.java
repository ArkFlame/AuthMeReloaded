package fr.xephi.authme.message;

import fr.xephi.authme.platform.BukkitCompatibilityAdapter;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PluginSettings;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Verifies that Messages caches the two message-path settings and skips work on plain messages.
 */
class MessagesCacheTest {

    /** Key without tags, so no per-key replacement loop runs. */
    private static final MessageKey KEY = MessageKey.UNKNOWN_USER;

    @Test
    void shouldReplaceTagsLiterallyIncludingSpecialCharacters() {
        Settings settings = settings(false, false);
        MessagesFileHandler handler = mock(MessagesFileHandler.class);
        given(handler.getMessage(anyString(), eq(null))).willReturn("%valid_chars|%valid_chars");
        Messages messages = new Messages(handler, null, settings, null);

        String replacement = "$1\\2%d";
        assertThat(messages.retrieveSingle("Tester", MessageKey.INVALID_NAME_CHARACTERS, replacement),
            equalTo(replacement + "|" + replacement));
    }

    @Test
    void shouldReplaceRepeatedUsernameTagsLiterally() {
        Settings settings = settings(false, false);
        MessagesFileHandler handler = mock(MessagesFileHandler.class);
        given(handler.getMessage(anyString(), eq(null))).willReturn("%username% said %username%");
        Messages messages = new Messages(handler, null, settings, null);

        assertThat(messages.retrieveSingle("$a\\b", MessageKey.UNKNOWN_USER),
            equalTo("$a\\b said $a\\b"));
    }

    @Test
    void shouldReadBothSettingsOnlyOnceForManyMessages() {
        Settings settings = settings(false, false);
        MessagesFileHandler handler = mock(MessagesFileHandler.class);
        given(handler.getMessage(anyString(), eq(null))).willReturn("Plain text");
        Messages messages = new Messages(handler, null, settings, null);

        for (int i = 0; i < 3; ++i) {
            assertEquals("Plain text", messages.retrieveSingle("Tester", KEY));
            assertEquals("Plain text", messages.retrieveSingle("Tester", KEY, new String[0]));
        }

        verify(settings, times(1)).getProperty(PluginSettings.MINIMESSAGE_ENABLED);
        verify(settings, times(1)).getProperty(PluginSettings.PER_PLAYER_LOCALE);
    }

    @Test
    void shouldNotCopyPlaceholderFreeMessage() {
        Settings settings = settings(false, false);
        MessagesFileHandler handler = mock(MessagesFileHandler.class);
        String plain = "No placeholders here";
        given(handler.getMessage(anyString(), eq(null))).willReturn(plain);
        Messages messages = new Messages(handler, null, settings, null);

        assertSame(plain, messages.retrieveSingle("Tester", KEY));
    }

    @Test
    void shouldPickUpMiniMessageSettingAfterReload() {
        Settings settings = settings(false, false);
        MessagesFileHandler handler = mock(MessagesFileHandler.class);
        String tagged = "<red>Hello</red>";
        given(handler.getMessage(anyString(), eq(null))).willReturn(tagged);
        Messages messages = new Messages(handler, null, settings, null);

        assertEquals(tagged, messages.retrieveSingle("Tester", KEY));

        given(settings.getProperty(PluginSettings.MINIMESSAGE_ENABLED)).willReturn(true);
        messages.reload(settings);

        assertTrue(messages.retrieveSingle("Tester", KEY).contains("§cHello"));
        verify(settings, times(2)).getProperty(PluginSettings.MINIMESSAGE_ENABLED);
    }

    @Test
    void shouldPickUpPerPlayerLocaleSettingAfterReload() {
        Settings settings = settings(false, false);
        MessagesFileHandler handler = mock(MessagesFileHandler.class);
        given(handler.getMessage(anyString(), eq(null))).willReturn("default");
        given(handler.getMessage(anyString(), eq("fr"))).willReturn("localise");
        BukkitCompatibilityAdapter adapter = mock(BukkitCompatibilityAdapter.class);
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Tester");
        given(player.getDisplayName()).willReturn("Tester");
        given(adapter.getPlayerLocale(player)).willReturn(Optional.of("fr_fr"));
        Messages messages = new Messages(handler, null, settings, adapter);

        assertEquals("default", messages.retrieveSingle(player, KEY));
        verify(settings, times(1)).getProperty(PluginSettings.PER_PLAYER_LOCALE);

        given(settings.getProperty(PluginSettings.PER_PLAYER_LOCALE)).willReturn(true);
        messages.reload(settings);

        assertEquals("localise", messages.retrieveSingle(player, KEY));
        verify(settings, times(2)).getProperty(PluginSettings.PER_PLAYER_LOCALE);
    }

    private static Settings settings(boolean miniMessage, boolean perPlayerLocale) {
        Settings settings = mock(Settings.class);
        given(settings.getProperty(PluginSettings.MINIMESSAGE_ENABLED)).willReturn(miniMessage);
        given(settings.getProperty(PluginSettings.PER_PLAYER_LOCALE)).willReturn(perPlayerLocale);
        return settings;
    }
}
