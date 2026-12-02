package fr.xephi.authme.settings;

import ch.jalu.configme.resource.YamlFileResource;
import com.google.common.io.Files;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.initialization.StartupTestExtension;
import fr.xephi.authme.process.register.RegistrationType;
import fr.xephi.authme.settings.properties.AuthMeSettingsRetriever;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.logging.Logger;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link SettingsValidator} and the startup errors it produces.
 */
@ExtendWith(StartupTestExtension.class)
class SettingsValidatorTest {

    @TempDir
    File dataFolder;

    @Test
    void shouldLoadOldKeyLayoutWithoutValidationErrors() throws IOException {
        // given: an old config with only legacy keys (combined timeout, email registration, lowercase backend)
        File configFile = TestConfigFiles.copyFromJar(
            TestHelper.PROJECT_ROOT + "settings/config-old.yml", dataFolder, "config.yml");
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
    void shouldAcceptZeroForOptionalTimeoutAndRecoverySettings() throws IOException {
        // given: 0 is documented as "disabled" for these keys
        File configFile = writeConfig(
            "settings:\n"
                + "  restrictions:\n"
                + "    loginTimeout: 0\n"
                + "    registerTimeout: 0\n"
                + "Security:\n"
                + "  recoveryCode:\n"
                + "    length: 0\n");

        // when
        List<String> errors = SettingsValidator.validate(new YamlFileResource(configFile).createReader());

        // then
        assertThat(errors, equalTo(List.of()));
    }

    @Test
    void shouldRejectNegativeOptionalTimeoutAndRecoverySettings() throws IOException {
        // given
        File configFile = writeConfig(
            "settings:\n"
                + "  restrictions:\n"
                + "    loginTimeout: -1\n"
                + "    registerTimeout: -2\n"
                + "Security:\n"
                + "  recoveryCode:\n"
                + "    length: -3\n");

        // when
        List<String> errors = SettingsValidator.validate(new YamlFileResource(configFile).createReader());

        // then
        assertThat(errors, hasItem(containsString("'settings.restrictions.loginTimeout': must not be negative")));
        assertThat(errors, hasItem(containsString("'settings.restrictions.registerTimeout': must not be negative")));
        assertThat(errors, hasItem(containsString("'Security.recoveryCode.length': must not be negative")));
    }

    @Test
    void shouldHandleBlankAndAbsentEnumValuesWithoutCrashing() throws IOException {
        // given: blank values that cannot match any enum constant; other enum keys are absent
        File configFile = writeConfig(
            "settings:\n"
                + "  registration:\n"
                + "    type: ''\n"
                + "  logLevel: '   '\n"
                + "  security:\n"
                + "    legacyHashes:\n"
                + "      - ''\n");
        YamlFileResource resource = new YamlFileResource(configFile);

        // when
        List<String> errors = SettingsValidator.validate(resource.createReader());
        Settings settings = new Settings(dataFolder, resource, new SettingsMigrationService(dataFolder),
            AuthMeSettingsRetriever.buildConfigurationData());

        // then: each blank value is reported clearly, startup succeeds, absent enums keep defaults
        assertThat(errors, hasItem(containsString("'" + RegistrationSettings.REGISTRATION_TYPE.getPath()
            + "': expected one of")));
        assertThat(errors, hasItem(containsString("'" + PluginSettings.LOG_LEVEL.getPath()
            + "': expected one of")));
        assertThat(errors, hasItem(containsString("'" + SecuritySettings.LEGACY_HASHES.getPath()
            + "': expected one of")));
        assertThat(settings.getProperty(RegistrationSettings.REGISTRATION_TYPE), equalTo(RegistrationType.PASSWORD));
        assertThat(settings.getProperty(PluginSettings.LOG_LEVEL), equalTo(PluginSettings.LOG_LEVEL.getDefaultValue()));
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

    @Test
    void shouldRejectBcryptCostAboveCap() throws IOException {
        File overCap = writeConfig("ExternalBoardOptions:\n  bCryptLog2Round: 18\n");
        List<String> errors = SettingsValidator.validate(new YamlFileResource(overCap).createReader());
        assertThat(errors, hasItem(containsString("'" + HooksSettings.BCRYPT_LOG2_ROUND.getPath()
            + "': must be between 4 and 17")));

        File atCap = writeConfig("ExternalBoardOptions:\n  bCryptLog2Round: 17\n");
        assertThat(SettingsValidator.validate(new YamlFileResource(atCap).createReader()), equalTo(List.of()));
    }

    @Test
    void shouldReportMissingOrWeakProxySecretOnlyWhenBungeeCordHookIsEnabled() throws IOException {
        // given: a backend with the BungeeCord hook enabled and no usable shared secret
        List<String> missing = SettingsValidator.validate(new YamlFileResource(writeConfig(
            "Hooks:\n  bungeecord: true\n  proxySharedSecret: ''\n")).createReader());
        List<String> placeholder = SettingsValidator.validate(new YamlFileResource(writeConfig(
            "Hooks:\n  bungeecord: true\n  proxySharedSecret: change-me\n")).createReader());
        List<String> hookOff = SettingsValidator.validate(new YamlFileResource(writeConfig(
            "Hooks:\n  bungeecord: false\n  proxySharedSecret: ''\n")).createReader());
        List<String> strong = SettingsValidator.validate(new YamlFileResource(writeConfig(
            "Hooks:\n  bungeecord: true\n  proxySharedSecret: 5f0c2a9e7b1d4386ac92e0f4b7d18a63\n")).createReader());

        // then
        assertThat(missing, hasItem(containsString("'" + HooksSettings.PROXY_SHARED_SECRET.getPath()
            + "': is not set")));
        assertThat(placeholder, hasItem(containsString("'" + HooksSettings.PROXY_SHARED_SECRET.getPath()
            + "': is a placeholder value")));
        assertThat(hookOff, equalTo(List.of()));
        assertThat(strong, equalTo(List.of()));
    }

    private File writeConfig(String content) throws IOException {
        File file = new File(dataFolder, "config.yml");
        Files.write(content.getBytes(StandardCharsets.UTF_8), file);
        return file;
    }
}
