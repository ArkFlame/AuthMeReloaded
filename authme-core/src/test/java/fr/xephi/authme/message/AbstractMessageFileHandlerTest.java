package fr.xephi.authme.message;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.message.updater.MessageUpdater;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PluginSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Tests for the localized lookup and fallback behavior of {@link AbstractMessageFileHandler}.
 */
class AbstractMessageFileHandlerTest {

    @TempDir
    File dataFolder;

    private Settings settings;
    private MessagesFileHandler handler;

    @BeforeEach
    void setUp() throws IOException {
        new File(dataFolder, MessagePathHelper.MESSAGES_FOLDER).mkdirs();
        writeFile("test", "error:\n  unregistered_user: 'Server text'\nlogin:\n  wrong_password: 'Server password'\n");
        writeFile("other", "error:\n  unregistered_user: 'Localized text'\n");

        settings = mock(Settings.class);
        given(settings.getProperty(PluginSettings.MESSAGES_LANGUAGE)).willReturn("test");
        handler = new MessagesFileHandler(dataFolder, settings, mock(MessageUpdater.class));
        ReflectionTestUtils.invokePostConstructMethods(handler);
    }

    @Test
    void shouldUseRequestedLocaleWhenKeyExists() {
        assertThat(handler.getMessage(MessageKey.UNKNOWN_USER.getKey(), "other"), equalTo("Localized text"));
    }

    @Test
    void shouldFallBackToServerLanguageWhenLocaleLacksKey() {
        assertThat(handler.getMessage(MessageKey.WRONG_PASSWORD.getKey(), "other"), equalTo("Server password"));
        assertThat(handler.getMessageIfExists(MessageKey.WRONG_PASSWORD.getKey(), "other"),
            equalTo("Server password"));
    }

    @Test
    void shouldFallBackForUnknownLocaleWithoutEmptyResult() {
        assertThat(handler.getMessage(MessageKey.UNKNOWN_USER.getKey(), "zz"), equalTo("Server text"));
        assertThat(handler.getMessage(MessageKey.WRONG_PASSWORD.getKey(), null), equalTo("Server password"));
    }

    @Test
    void shouldNotReadLanguageSettingForLocalizedLookups() {
        clearInvocations(settings);
        for (int i = 0; i < 5; ++i) {
            handler.getMessage(MessageKey.UNKNOWN_USER.getKey(), "other");
            handler.getMessage(MessageKey.WRONG_PASSWORD.getKey(), "zz");
        }
        verify(settings, never()).getProperty(PluginSettings.MESSAGES_LANGUAGE);
    }

    @Test
    void shouldFallBackForNullAndBlankLanguages() {
        String key = MessageKey.UNKNOWN_USER.getKey();
        assertThat(handler.getMessage(key, null), equalTo("Server text"));
        assertThat(handler.getMessage(key, ""), equalTo("Server text"));
        assertThat(handler.getMessage(key, "   "), equalTo("Server text"));
        assertThat(new File(dataFolder, "messages/messages_   .yml").exists(), equalTo(false));
    }

    @Test
    void shouldRefreshCachedLocalizedFileOnlyOnReload() throws IOException {
        String key = MessageKey.UNKNOWN_USER.getKey();
        assertThat(handler.getMessage(key, "other"), equalTo("Localized text"));
        writeFile("other", "error:\n  unregistered_user: 'Changed text'\n");
        assertThat(handler.getMessage(key, "other"), equalTo("Localized text"));
        handler.reload();
        assertThat(handler.getMessage(key, "other"), equalTo("Changed text"));
    }

    @Test
    void shouldHandleMissingKeyAndLookupBeforeReload() {
        MessagesFileHandler fresh = new MessagesFileHandler(dataFolder, settings, mock(MessageUpdater.class));
        assertThat(fresh.getMessageIfExists(MessageKey.UNKNOWN_USER.getKey()), nullValue());
        assertThat(fresh.getMessage("does.not.exist"), equalTo("Error retrieving message 'does.not.exist'"));
        assertThat(handler.getMessageIfExists("does.not.exist"), nullValue());
        assertThat(handler.getMessage("does.not.exist", "other"),
            equalTo("Error retrieving message 'does.not.exist'"));
    }

    @Test
    void shouldPickUpLanguageChangeOnReload() {
        given(settings.getProperty(PluginSettings.MESSAGES_LANGUAGE)).willReturn("other");
        handler.reload();
        assertThat(handler.getMessage(MessageKey.UNKNOWN_USER.getKey()), equalTo("Localized text"));
    }

    private void writeFile(String language, String content) throws IOException {
        File file = new File(dataFolder, MessagePathHelper.createMessageFilePath(language));
        Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
    }
}
