package fr.xephi.authme.settings;

import ch.jalu.configme.configurationdata.ConfigurationData;
import ch.jalu.configme.resource.PropertyReader;
import ch.jalu.configme.resource.PropertyResource;
import ch.jalu.configme.resource.YamlFileResource;
import com.google.common.io.Files;
import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.initialization.DataFolder;
import fr.xephi.authme.initialization.StartupTestExtension;
import fr.xephi.authme.output.LogLevel;
import fr.xephi.authme.process.register.RegisterSecondaryArgument;
import fr.xephi.authme.process.register.RegistrationType;
import fr.xephi.authme.security.HashAlgorithm;
import fr.xephi.authme.settings.properties.AuthMeSettingsRetriever;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static fr.xephi.authme.settings.properties.DatabaseSettings.MYSQL_COL_SALT;
import static fr.xephi.authme.settings.properties.PluginSettings.ENABLE_PERMISSION_CHECK;
import static fr.xephi.authme.settings.properties.PluginSettings.LOG_LEVEL;
import static fr.xephi.authme.settings.properties.PluginSettings.MESSAGES_LANGUAGE;
import static fr.xephi.authme.settings.properties.PluginSettings.REGISTERED_GROUP;
import static fr.xephi.authme.settings.properties.PluginSettings.UNREGISTERED_GROUP;
import static fr.xephi.authme.settings.properties.RegistrationSettings.DELAY_JOIN_MESSAGE;
import static fr.xephi.authme.settings.properties.RegistrationSettings.REGISTER_SECOND_ARGUMENT;
import static fr.xephi.authme.settings.properties.RegistrationSettings.REGISTRATION_TYPE;
import static fr.xephi.authme.settings.properties.RestrictionSettings.ALLOWED_NICKNAME_CHARACTERS;
import static fr.xephi.authme.settings.properties.RestrictionSettings.FORCE_SPAWN_LOCATION_AFTER_LOGIN;
import static fr.xephi.authme.settings.properties.RestrictionSettings.FORCE_SPAWN_ON_WORLDS;
import static fr.xephi.authme.settings.properties.SecuritySettings.LEGACY_HASHES;
import static fr.xephi.authme.settings.properties.SecuritySettings.PASSWORD_HASH;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link SettingsMigrationService}.
 */
@ExtendWith(StartupTestExtension.class)
class SettingsMigrationServiceTest {

    private static final String OLD_CONFIG_FILE = TestHelper.PROJECT_ROOT + "settings/config-old.yml";

    @TempDir
    File dataFolder;

    /*
     * When settings are loaded, test that migrations are applied and immediately available in memory;
     * with persist enabled, also test that they are persisted to disk, i.e. reloading the file
     * requires no further migrations.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPerformMigrationsAndOptionallyPersistToDisk(boolean persist) throws IOException {
        // given
        File configFile = TestConfigFiles.copyFromJar(OLD_CONFIG_FILE, dataFolder, "config.yml");
        TestMigrationServiceExtension migrationService = new TestMigrationServiceExtension(dataFolder);
        ConfigurationData configurationData = AuthMeSettingsRetriever.buildConfigurationData();

        // when
        Settings settings = new Settings(dataFolder, new YamlFileResource(configFile), migrationService, configurationData);
        if (persist) {
            settings = new Settings(dataFolder, new YamlFileResource(configFile), migrationService, configurationData);
        }

        // then
        verifyHasUpToDateSettings(settings);
        if (persist) {
            assertThat(migrationService.returnedValues, contains(true, false));
        } else {
            assertThat(migrationService.returnedValues, contains(true));
        }
    }

    @Test
    void shouldMigrateLegacyConfigAndReloadWithoutLosingValues() throws IOException {
        // given: a legacy config plus two current keys with distinctive values that must survive
        File configFile = TestConfigFiles.copyFromJar(OLD_CONFIG_FILE, dataFolder, "config.yml");
        replaceInConfig(configFile, "mySQLHost: 127.0.0.1", "mySQLHost: db.example.test");
        replaceInConfig(configFile, "messagesLanguage: en", "messagesLanguage: de");
        TestMigrationServiceExtension migrationService = new TestMigrationServiceExtension(dataFolder);

        // when: one load migrates and persists, the second load re-reads the migrated file
        Settings first = new Settings(dataFolder, new YamlFileResource(configFile), migrationService,
            AuthMeSettingsRetriever.buildConfigurationData());
        Settings second = new Settings(dataFolder, new YamlFileResource(configFile), migrationService,
            AuthMeSettingsRetriever.buildConfigurationData());

        // then: migration ran once only, and both loads see migrated and untouched values alike
        assertThat(migrationService.returnedValues, contains(true, false));
        for (Settings settings : Arrays.asList(first, second)) {
            verifyHasUpToDateSettings(settings);
            assertThat(settings.getProperty(DatabaseSettings.MYSQL_HOST), equalTo("db.example.test"));
            assertThat(settings.getProperty(MESSAGES_LANGUAGE), equalTo("de"));
        }
    }

    @Test
    void shouldMigrateOldColumnGroupKeyToDataSource() throws IOException {
        // given: the column group setting used to live under ExternalBoardOptions
        File configFile = writeConfig(
            "ExternalBoardOptions:\n"
                + "  mySQLColumnGroup: forum_group\n");

        // when
        Settings settings = new Settings(dataFolder, new YamlFileResource(configFile),
            new SettingsMigrationService(dataFolder), AuthMeSettingsRetriever.buildConfigurationData());

        // then
        assertThat(settings.getProperty(DatabaseSettings.MYSQL_COL_GROUP), equalTo("forum_group"));
    }

    @Test
    void shouldReadColumnGroupFromDataSourceKey() throws IOException {
        // given
        File configFile = writeConfig(
            "DataSource:\n"
                + "  mySQLColumnGroup: new_group\n");

        // when
        Settings settings = new Settings(dataFolder, new YamlFileResource(configFile),
            new SettingsMigrationService(dataFolder), AuthMeSettingsRetriever.buildConfigurationData());

        // then
        assertThat(settings.getProperty(DatabaseSettings.MYSQL_COL_GROUP), equalTo("new_group"));
    }

    private File writeConfig(String content) throws IOException {
        File file = new File(dataFolder, "config.yml");
        Files.write(content.getBytes(StandardCharsets.UTF_8), file);
        return file;
    }

    private static void replaceInConfig(File configFile, String from, String to) throws IOException {
        List<String> lines = Files.readLines(configFile, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); ++i) {
            lines.set(i, lines.get(i).replace(from, to));
        }
        Files.write(String.join("\n", lines).getBytes(StandardCharsets.UTF_8), configFile);
    }

    @Test
    void shouldKeepOldOtherAccountsSettings() throws IOException {
        // given
        File configFile = TestConfigFiles.copyFromJar(OLD_CONFIG_FILE, dataFolder, "config.yml");
        PropertyResource resource = new YamlFileResource(configFile);
        SettingsMigrationService migrationService = new SettingsMigrationService(dataFolder);

        // when
        migrationService.performMigrations(resource.createReader(), AuthMeSettingsRetriever.buildConfigurationData());

        // then
        assertThat(migrationService.hasOldOtherAccountsCommand(), equalTo(true));
        assertThat(migrationService.getOldOtherAccountsCommand(), equalTo("msg admin %playername% has a lot of accounts!"));
        assertThat(migrationService.getOldOtherAccountsCommandThreshold(), equalTo(5));
    }

    @Test
    void shouldListDeprecatedKeysAsSeparateEntries() {
        // given/when
        String[] deprecated = ReflectionTestUtils.getFieldValue(
            SettingsMigrationService.class, null, "DEPRECATED_PROPERTIES");

        // then
        assertThat(Arrays.asList(deprecated), hasItems(
            "settings.restrictions.otherAccountsCmdThreshold", "DataSource.mySQLDriverClassName"));
    }

    @Test
    void shouldNotModifyDefaultLegacyHashesDuringMigration() {
        // given: no legacy hashes in the resource, so determineValue returns the shared default set
        Set<HashAlgorithm> originalDefaults = new HashSet<>(SecuritySettings.LEGACY_HASHES.getDefaultValue());
        PropertyReader reader = mock(PropertyReader.class);
        given(reader.getObject(SecuritySettings.PASSWORD_HASH.getPath())).willReturn("SHA1");
        ConfigurationData configurationData = AuthMeSettingsRetriever.buildConfigurationData();

        // when
        boolean changed = new SettingsMigrationService(dataFolder).performMigrations(reader, configurationData);

        // then
        assertThat(changed, equalTo(true));
        assertThat(SecuritySettings.LEGACY_HASHES.getDefaultValue(), equalTo(originalDefaults));
        assertThat(configurationData.getValue(SecuritySettings.LEGACY_HASHES), hasItem(HashAlgorithm.SHA1));
    }

    private void verifyHasUpToDateSettings(Settings settings) throws IOException {
        assertThat(settings.getProperty(ALLOWED_NICKNAME_CHARACTERS), equalTo(ALLOWED_NICKNAME_CHARACTERS.getDefaultValue()));
        assertThat(settings.getProperty(DELAY_JOIN_MESSAGE), equalTo(true));
        assertThat(settings.getProperty(FORCE_SPAWN_LOCATION_AFTER_LOGIN), equalTo(true));
        assertThat(settings.getProperty(FORCE_SPAWN_ON_WORLDS), contains("survival", "survival_nether", "creative"));
        assertThat(settings.getProperty(LOG_LEVEL), equalTo(LogLevel.INFO));
        assertThat(settings.getProperty(REGISTRATION_TYPE), equalTo(RegistrationType.EMAIL));
        assertThat(settings.getProperty(REGISTER_SECOND_ARGUMENT), equalTo(RegisterSecondaryArgument.CONFIRMATION));
        assertThat(settings.getProperty(ENABLE_PERMISSION_CHECK), equalTo(true));
        assertThat(settings.getProperty(REGISTERED_GROUP), equalTo("unLoggedinGroup"));
        assertThat(settings.getProperty(UNREGISTERED_GROUP), equalTo(""));
        assertThat(settings.getProperty(PASSWORD_HASH), equalTo(HashAlgorithm.SHA256));
        assertThat(settings.getProperty(LEGACY_HASHES), contains(HashAlgorithm.PBKDF2, HashAlgorithm.WORDPRESS, HashAlgorithm.SHA512));
        assertThat(settings.getProperty(MYSQL_COL_SALT), equalTo("salt_col_name"));

        // Check migration of old setting to email.html
        assertThat(Files.readLines(new File(dataFolder, "email.html"), StandardCharsets.UTF_8),
            contains("Dear <playername />, <br /><br /> This is your new AuthMe password for the server "
                + "<br /><br /> <servername /> : <br /><br /> <generatedpass /><br /><image /><br />Do not forget to "
                + "change password after login! <br /> /changepassword <generatedpass /> newPassword"));
    }

    private static class TestMigrationServiceExtension extends SettingsMigrationService {
        private List<Boolean> returnedValues = new ArrayList<>();

        TestMigrationServiceExtension(@DataFolder File pluginFolder) {
            super(pluginFolder);
        }

        @Override
        protected boolean performMigrations(PropertyReader reader, ConfigurationData configurationData) {
            boolean result = super.performMigrations(reader, configurationData);
            returnedValues.add(result);
            return result;
        }
    }
}
