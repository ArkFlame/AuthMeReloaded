package fr.xephi.authme.settings;

import ch.jalu.configme.resource.YamlFileResource;
import com.google.common.io.Files;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.process.register.RegistrationType;
import fr.xephi.authme.settings.properties.AuthMeSettingsRetriever;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.logging.Logger;

import static fr.xephi.authme.TestHelper.getJarFile;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link SettingsValidator} and the startup errors it produces.
 */
class SettingsValidatorTest {

    @TempDir
    File dataFolder;

    @BeforeAll
    static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @Test
    void shouldLoadOldKeyLayoutWithoutValidationErrors() throws IOException {
        // given: an old config with only legacy keys (combined timeout, email registration, lowercase backend)
        File configFile = new File(dataFolder, "config.yml");
        Files.copy(getJarFile(TestHelper.PROJECT_ROOT + "settings/config-old.yml"), configFile);
        YamlFileResource resource = new YamlFileResource(configFile);

        // when
        List<String> errors = SettingsValidator.validate(resource.createReader());
        Settings settings = new Settings(dataFolder, resource,
            new SettingsMigrationService(dataFolder), AuthMeSettingsRetriever.buildConfigurationData());

        // then: no false errors and the old key is still migrated
        assertThat(errors, equalTo(List.of()));
        assertThat(settings.getProperty(RegistrationSettings.REGISTRATION_TYPE), equalTo(RegistrationType.EMAIL));
    }

    @Test
    void shouldReportClearErrorsForImpossibleValues() throws IOException {
        // given
        File configFile = writeConfig(
            "DataSource:\n"
                + "  poolSize: 0\n"
                + "settings:\n"
                + "  sessions:\n"
                + "    timeout: -5\n"
                + "  registration:\n"
                + "    type: NOT_A_TYPE\n"
                + "  security:\n"
                + "    passwordHash: NOT_A_HASH\n"
                + "Email:\n"
                + "  mailAccount: 'user@example.com'\n"
                + "  mailPassword: ''\n");

        // when
        List<String> errors = SettingsValidator.validate(new YamlFileResource(configFile).createReader());

        // then
        assertThat(errors, hasItem(containsString("'settings.sessions.timeout': must be greater than zero")));
        assertThat(errors, hasItem(containsString("'DataSource.poolSize': must be greater than zero")));
        assertThat(errors, hasItem(containsString("'settings.registration.type': expected one of PASSWORD, EMAIL")));
        assertThat(errors, hasItem(containsString("'settings.security.passwordHash': expected one of")));
        assertThat(errors, hasItem(containsString("'Email.mailPassword': must not be empty when email is used")));
    }

    @Test
    void shouldLogClearStartupErrorForInvalidValue() throws IOException {
        // given
        Logger logger = TestHelper.setupLogger();
        File configFile = writeConfig("settings:\n  sessions:\n    timeout: -5\n");
        SettingsMigrationService migrationService = new SettingsMigrationService(dataFolder);

        // when
        migrationService.performMigrations(new YamlFileResource(configFile).createReader(),
            AuthMeSettingsRetriever.buildConfigurationData());

        // then
        verify(logger).warning(argThat((String message) -> message.contains("CONFIGURATION ERROR")
            && message.contains("settings.sessions.timeout") && message.contains("-5")));
    }

    private File writeConfig(String content) throws IOException {
        File file = new File(dataFolder, "config.yml");
        Files.write(content.getBytes(StandardCharsets.UTF_8), file);
        return file;
    }
}
