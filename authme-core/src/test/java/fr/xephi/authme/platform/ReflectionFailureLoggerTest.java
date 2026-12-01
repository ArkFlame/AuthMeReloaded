package fr.xephi.authme.platform;

import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class ReflectionFailureLoggerTest {

    private Logger logger;
    private RecordingHandler handler;
    private Level previousLevel;

    @BeforeEach
    void setUp() {
        ReflectionFailureLogger.reset();
        logger = Logger.getLogger(ReflectionFailureLogger.class.getName());
        previousLevel = logger.getLevel();
        logger.setLevel(Level.FINE);
        handler = new RecordingHandler();
        logger.addHandler(handler);
    }

    @AfterEach
    void tearDown() {
        logger.removeHandler(handler);
        logger.setLevel(previousLevel);
        ReflectionFailureLogger.reset();
    }

    @Test
    void logsOnlyFirstFailurePerProbeAndNamesIt() {
        Exception cause = new NoSuchMethodException("getLocale");

        ReflectionFailureLogger.logOnce("Player#getLocale", cause);
        ReflectionFailureLogger.logOnce("Player#getLocale", cause);
        ReflectionFailureLogger.logOnce("Player#getLocale", cause);

        assertThat(handler.records, hasSize(1));
        LogRecord record = handler.records.get(0);
        assertThat(record.getLevel(), is(Level.FINE));
        assertThat(record.getMessage(), containsString("Player#getLocale"));
        assertThat(record.getThrown(), is(cause));
    }

    @Test
    void resetRestartsLogOnceThrottlingAndIsIdempotent() {
        Exception cause = new NoSuchMethodException("afterReload");

        ReflectionFailureLogger.logOnce("ReloadProbe", cause);
        assertThat(handler.records, hasSize(1));

        ReflectionFailureLogger.reset();
        ReflectionFailureLogger.reset();

        ReflectionFailureLogger.logOnce("ReloadProbe", cause);
        assertThat(handler.records, hasSize(2));
        assertThat(handler.records.get(1).getMessage(), containsString("ReloadProbe"));
    }

    @Test
    void logsEachDistinctProbeOnce() {
        ReflectionFailureLogger.logOnce("Block#isPassable", null);
        ReflectionFailureLogger.logOnce("World#getGameRuleValue(spawnRadius)", null);

        assertThat(handler.records, hasSize(2));
    }

    @Test
    void throttlingIsThreadSafe() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS), "worker did not start");
                    ReflectionFailureLogger.logOnce("SharedProbe", null);
                    return null;
                });
            }
            start.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(5, TimeUnit.SECONDS), is(true));
        } finally {
            pool.shutdownNow();
        }
        assertThat(handler.records, hasSize(1));
    }

    @Test
    void spawnRadiusKeepsZeroFallbackAndLogsOnlyOnce() {
        AbstractSpigotPlatformAdapter adapter = new AbstractSpigotPlatformAdapter() {
            @Override
            public String getPlatformName() {
                return "test";
            }
        };
        World world = mock(World.class);
        given(world.getGameRuleValue("spawnRadius")).willThrow(new IllegalStateException("no gamerule"));

        assertThat(adapter.getSpawnRadius(world), is(0));
        assertThat(adapter.getSpawnRadius(world), is(0));

        List<LogRecord> records = recordsFor("spawnRadius");
        assertThat(records, hasSize(1));
    }

    @Test
    void foliaInvokeLogsMethodNameOnceAndStillReturnsNull() throws Exception {
        Method throwing = ThrowingTarget.class.getMethod("boom");

        assertThat(FoliaSchedulerProvider.invoke(throwing, new ThrowingTarget()), is((Object) null));
        assertThat(FoliaSchedulerProvider.invoke(throwing, new ThrowingTarget()), is((Object) null));

        List<LogRecord> records = recordsFor("Folia#boom");
        assertThat(records, hasSize(1));
        assertThat(records.get(0).getThrown(), instanceOf(InvocationTargetException.class));
    }

    private List<LogRecord> recordsFor(String fragment) {
        return handler.records.stream()
            .filter(record -> record.getMessage().contains(fragment))
            .collect(Collectors.toList());
    }

    public static final class ThrowingTarget {
        public void boom() {
            throw new IllegalStateException("rejected");
        }
    }

    private static final class RecordingHandler extends Handler {
        private final List<LogRecord> records = new ArrayList<>();

        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
            // No buffered records.
        }

        @Override
        public void close() {
            records.clear();
        }
    }
}
