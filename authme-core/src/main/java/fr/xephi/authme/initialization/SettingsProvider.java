package fr.xephi.authme.initialization;

import ch.jalu.configme.configurationdata.ConfigurationData;
import ch.jalu.configme.resource.PropertyResource;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.service.yaml.YamlFileResourceProvider;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SettingsMigrationService;
import fr.xephi.authme.settings.properties.AuthMeSettingsRetriever;
import fr.xephi.authme.util.FileUtils;

import javax.inject.Inject;
import javax.inject.Provider;
import java.io.File;

/**
 * Initializes the settings. The configuration file is read only once: subsequent requests return
 * the same instance so that no duplicate file reads or configuration-data builds occur.
 */
public class SettingsProvider implements Provider<Settings> {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(SettingsProvider.class);

    @Inject
    @DataFolder
    private File dataFolder;
    @Inject
    private SettingsMigrationService migrationService;

    private volatile Settings settings;

    /**
     * Loads the plugin's settings, or returns the previously loaded instance.
     *
     * @return the settings instance
     * @throws IllegalStateException if the settings could not be constructed
     */
    @Override
    public synchronized Settings get() {
        Settings current = settings;
        if (current != null) {
            return current;
        }
        try {
            current = loadSettings();
            settings = current;
            return current;
        } catch (RuntimeException e) {
            logger.logException("Could not load the settings:", e);
            throw new IllegalStateException("Error during initialization of settings", e);
        }
    }

    /** Reads and parses the configuration file. Overridable for tests. */
    protected Settings loadSettings() {
        File configFile = new File(dataFolder, "config.yml");
        if (!configFile.exists()) {
            FileUtils.create(configFile);
        }
        PropertyResource resource = YamlFileResourceProvider.loadFromFile(configFile);
        ConfigurationData configurationData = AuthMeSettingsRetriever.buildConfigurationData();
        return new Settings(dataFolder, resource, migrationService, configurationData);
    }
}
