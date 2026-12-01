package fr.xephi.authme.message;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.message.updater.MessageUpdater;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PluginSettings;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static fr.xephi.authme.TestHelper.await;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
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

    @Test
    void shouldLoadDifferentLocalesConcurrently() throws InterruptedException {
        Map<String, AtomicInteger> loads = new ConcurrentHashMap<>();
        CountDownLatch slowEntered = new CountDownLatch(1);
        CountDownLatch releaseSlow = new CountDownLatch(1);
        ReflectionTestUtils.setField(AbstractMessageFileHandler.class, handler, "languageLoader",
            (Function<String, FileConfiguration>) language -> {
                loads.computeIfAbsent(language, key -> new AtomicInteger()).incrementAndGet();
                if (language.equals("slow")) {
                    slowEntered.countDown();
                    await(releaseSlow);
                }
                FileConfiguration config = new YamlConfiguration();
                config.set("code", language);
                return config;
            });

        Thread slow = new Thread(() -> handler.getMessageIfExists("code", "slow"));
        slow.start();
        assertThat(slowEntered.await(3, TimeUnit.SECONDS), is(true));
        try {
            // A different locale must not wait for the slow locale's YAML read.
            assertThat(handler.getMessageIfExists("code", "fast"), equalTo("fast"));
        } finally {
            releaseSlow.countDown();
            slow.join(3000);
        }
        assertThat(slow.isAlive(), is(false));
        assertThat(loads.get("slow").get(), equalTo(1));
    }

    @Test
    void shouldLoadSameLocaleOnlyOnceUnderConcurrentLookups() throws InterruptedException {
        AtomicInteger loads = new AtomicInteger();
        CountDownLatch loaderEntered = new CountDownLatch(1);
        CountDownLatch releaseLoader = new CountDownLatch(1);
        ReflectionTestUtils.setField(AbstractMessageFileHandler.class, handler, "languageLoader",
            (Function<String, FileConfiguration>) language -> {
                if (loads.incrementAndGet() == 1) {
                    loaderEntered.countDown();
                    await(releaseLoader);
                }
                FileConfiguration config = new YamlConfiguration();
                config.set("code", language);
                return config;
            });

        int workers = 4;
        CountDownLatch start = new CountDownLatch(1);
        Thread[] threads = new Thread[workers];
        for (int i = 0; i < workers; ++i) {
            threads[i] = new Thread(() -> { await(start); handler.getMessageIfExists("code", "shared"); });
            threads[i].start();
        }
        start.countDown();
        assertThat(loaderEntered.await(3, TimeUnit.SECONDS), is(true));
        releaseLoader.countDown();
        for (Thread thread : threads) {
            thread.join(3000);
            assertThat(thread.isAlive(), is(false));
        }
        assertThat(loads.get(), equalTo(1));
    }

    @Test
    void shouldReuseBoundedCacheForMissingLocales() {
        AtomicInteger loads = new AtomicInteger();
        ReflectionTestUtils.setField(AbstractMessageFileHandler.class, handler, "languageLoader",
            (Function<String, FileConfiguration>) language -> {
                loads.incrementAndGet();
                return null;
            });

        for (int i = 0; i < 64; ++i) {
            handler.getMessageIfExists("code", "missing" + i);
        }
        assertThat(loads.get(), equalTo(64));

        // The 65th unknown locale must also be cached (one entry is evicted), so a repeat
        // lookup does not repeat the File.exists + classloader scan.
        handler.getMessageIfExists("code", "missing64");
        handler.getMessageIfExists("code", "missing64");
        assertThat(loads.get(), equalTo(65));

        Set<?> unavailable = ReflectionTestUtils.getFieldValue(
            AbstractMessageFileHandler.class, handler, "unavailableLanguages");
        assertThat(unavailable.size(), is(64));
    }

    private void writeFile(String language, String content) throws IOException {
        File file = new File(dataFolder, MessagePathHelper.createMessageFilePath(language));
        Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
    }
}
