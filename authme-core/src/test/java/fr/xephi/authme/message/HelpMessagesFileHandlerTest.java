package fr.xephi.authme.message;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static fr.xephi.authme.TestHelper.await;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link HelpMessagesFileHandler}.
 */
class HelpMessagesFileHandlerTest {

    @TempDir
    File dataFolder;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @Test
    void shouldLoadDefaultConfigurationOnlyOnceUnderConcurrentFirstCalls() throws InterruptedException {
        CountingHandler handler = new CountingHandler(dataFolder, mock(Settings.class));
        int workers = 4;
        CountDownLatch start = new CountDownLatch(1);
        Thread[] threads = new Thread[workers];
        for (int i = 0; i < workers; ++i) {
            threads[i] = new Thread(() -> {
                await(start);
                assertThat(handler.getMessage("missing.key"), equalTo("fallback"));
            });
            threads[i].start();
        }
        start.countDown();
        // The first loader parks until all other threads are blocked on the monitor.
        await(handler.loaderEntered);
        handler.releaseLoader.countDown();
        for (Thread thread : threads) {
            thread.join(3000);
            assertThat(thread.isAlive(), is(false));
        }
        assertThat(handler.loads.get(), equalTo(1));
    }

    private static final class CountingHandler extends HelpMessagesFileHandler {
        private final AtomicInteger loads = new AtomicInteger();
        private final CountDownLatch loaderEntered = new CountDownLatch(1);
        private final CountDownLatch releaseLoader = new CountDownLatch(1);

        private CountingHandler(File dataFolder, Settings settings) {
            super(dataFolder, settings);
        }

        @Override
        FileConfiguration loadDefaultConfiguration() {
            if (loads.incrementAndGet() == 1) {
                loaderEntered.countDown();
                try {
                    if (!releaseLoader.await(3, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Test did not release the default loader in time");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while waiting in test loader", e);
                }
            }
            FileConfiguration configuration = new YamlConfiguration();
            configuration.set("missing.key", "fallback");
            return configuration;
        }
    }
}
