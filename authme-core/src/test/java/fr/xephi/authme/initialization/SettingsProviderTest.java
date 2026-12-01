package fr.xephi.authme.initialization;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SettingsMigrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Test for {@link SettingsProvider}.
 */
@ExtendWith({MockitoExtension.class, StartupTestExtension.class})
class SettingsProviderTest {

    @Mock
    private SettingsMigrationService migrationService;

    private TestProvider provider;

    @BeforeEach
    void setup() {
        provider = new TestProvider();
        ReflectionTestUtils.setField(SettingsProvider.class, provider, "dataFolder", mock(File.class));
        ReflectionTestUtils.setField(SettingsProvider.class, provider, "migrationService", migrationService);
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
