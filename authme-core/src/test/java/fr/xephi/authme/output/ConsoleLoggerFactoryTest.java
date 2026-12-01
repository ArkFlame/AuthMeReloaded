package fr.xephi.authme.output;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Test for {@link ConsoleLoggerFactory}.
 */
class ConsoleLoggerFactoryTest {

    @BeforeAll
    static void initLogger() {
        removeSettingsAndClearMap();
        TestHelper.setupLogger();
    }

    @AfterEach
    void resetConsoleLoggerFactoryToDefaults() {
        removeSettingsAndClearMap();
    }

    private static void removeSettingsAndClearMap() {
        ReflectionTestUtils.setField(ConsoleLoggerFactory.class, null, "settings", null);
        getConsoleLoggerMap().clear();
    }

    @Test
    void shouldCreateLoggerWithProperNameAndDefaultLogLevel() {
        ConsoleLogger logger = ConsoleLoggerFactory.get(AuthMe.class);

        assertThat(logger.getName(), equalTo("fr.xephi.authme.AuthMe"));
        assertThat(logger.getLogLevel(), equalTo(LogLevel.INFO));
        assertThat(getConsoleLoggerMap().keySet(), contains("fr.xephi.authme.AuthMe"));
    }

    @Test
    void shouldReturnSameInstanceForName() {
        ConsoleLogger logger1 = ConsoleLoggerFactory.get(String.class);
        ConsoleLogger logger2 = ConsoleLoggerFactory.get(Number.class);
        ConsoleLogger logger3 = ConsoleLoggerFactory.get(String.class);

        assertThat(ConsoleLoggerFactory.getTotalLoggers(), equalTo(2));
        assertThat(logger3, sameInstance(logger1));
        assertThat(logger2, not(sameInstance(logger1)));
    }

    @Test
    void shouldClearCacheAndSettingsAndBeIdempotent() {
        Settings settings = mock(Settings.class);
        given(settings.getProperty(SecuritySettings.USE_LOGGING)).willReturn(false);
        ConsoleLoggerFactory.get(String.class);
        ConsoleLoggerFactory.reloadSettings(settings);

        ConsoleLoggerFactory.clear();
        ConsoleLoggerFactory.clear();

        assertThat(ConsoleLoggerFactory.getTotalLoggers(), equalTo(0));
        assertThat(getConsoleLoggerMap().isEmpty(), equalTo(true));
        assertThat(ReflectionTestUtils.getFieldValue(ConsoleLoggerFactory.class, null, "settings"), nullValue());
    }

    @Test
    void shouldInitializeAccordingToSettings() {
        Settings settings = mock(Settings.class);
        given(settings.getProperty(PluginSettings.LOG_LEVEL)).willReturn(LogLevel.FINE);
        given(settings.getProperty(SecuritySettings.USE_LOGGING)).willReturn(false);
        ConsoleLogger existingLogger = ConsoleLoggerFactory.get(String.class);

        ConsoleLoggerFactory.reloadSettings(settings);
        ConsoleLogger newLogger = ConsoleLoggerFactory.get(AuthMe.class);

        assertThat(existingLogger.getLogLevel(), equalTo(LogLevel.FINE));
        assertThat(newLogger.getLogLevel(), equalTo(LogLevel.FINE));
    }

    private static Map<String, ConsoleLogger> getConsoleLoggerMap() {
        return ReflectionTestUtils.getFieldValue(ConsoleLoggerFactory.class, null, "consoleLoggers");
    }
}
