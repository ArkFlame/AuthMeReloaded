package fr.xephi.authme.initialization;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SettingsMigrationService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.lang.reflect.Field;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Test for {@link SettingsProvider}.
 */
@ExtendWith(MockitoExtension.class)
class SettingsProviderTest {

    @Mock
    private SettingsMigrationService migrationService;

    private TestProvider provider;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void setup() throws Exception {
        provider = new TestProvider();
        setField("dataFolder", mock(File.class));
        setField("migrationService", migrationService);
        provider.settingsStub = mock(Settings.class);
    }

    @Test
    void shouldReadSettingsOnlyOnce() {
        assertSame(provider.settingsStub, provider.get());
        assertSame(provider.settingsStub, provider.get());

        assertThat(provider.loadCount, is(1));
    }

    @Test
    void shouldFailWithClearErrorWhenSettingsCannotBeLoaded() {
        provider.failure = new IllegalStateException("invalid config.yml");

        IllegalStateException exception = assertThrows(IllegalStateException.class, provider::get);

        assertThat(exception.getMessage(), containsString("Error during initialization of settings"));
        assertThat(provider.loadCount, is(1));
    }

    private void setField(String name, Object value) throws Exception {
        Field field = SettingsProvider.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(provider, value);
    }

    private static class TestProvider extends SettingsProvider {
        private Settings settingsStub;
        private RuntimeException failure;
        private int loadCount;

        @Override
        protected Settings loadSettings() {
            ++loadCount;
            if (failure != null) {
                throw failure;
            }
            return settingsStub;
        }
    }
}
