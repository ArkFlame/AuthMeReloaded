package fr.xephi.authme.settings.properties;

import ch.jalu.configme.SettingsManager;
import ch.jalu.configme.SettingsManagerBuilder;
import ch.jalu.configme.configurationdata.ConfigurationData;
import ch.jalu.configme.properties.Property;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.stringContainsInOrder;

/**
 * Test for {@link AuthMeSettingsRetriever}.
 */
class AuthMeSettingsRetrieverTest {

    @Test
    void shouldReturnAllProperties() {
        // given / when
        ConfigurationData configurationData = AuthMeSettingsRetriever.buildConfigurationData();

        // then
        // Note ljacqu 20161123: Check that the number of properties returned corresponds to what we expect with
        // an error margin of 10: this prevents us from having to adjust the test every time the config is changed.
        // If this test fails, replace the first argument in closeTo() with the new number of properties
        assertThat((double) configurationData.getProperties().size(),
            closeTo(217, 10));
    }

    @Test
    void shouldGroupPropertiesIntoOrderedSectionsWithoutDuplicateRoots() {
        // given / when
        List<Property<?>> properties = AuthMeSettingsRetriever.buildConfigurationData().getProperties();
        List<String> roots = new ArrayList<>();
        String previousRoot = "";
        int previousSection = -1;
        for (Property<?> property : properties) {
            String root = property.getPath().split("\\.", 2)[0];
            int section = AuthMeSettingsRetriever.sectionOf(property.getPath());
            if (!root.equals(previousRoot)) {
                roots.add(root);
                previousRoot = root;
            } else {
                assertThat("Sections must be ordered within root " + root, section >= previousSection, equalTo(true));
            }
            previousSection = section;
        }

        // then: one continuous block per root, with sections in the documented order
        Set<String> uniqueRoots = new HashSet<>(roots);
        assertThat(uniqueRoots.size(), equalTo(roots.size()));
        assertThat(roots.get(0), equalTo("DataSource"));
        assertThat(roots.indexOf("settings") < roots.indexOf("Protection"), equalTo(true));
        assertThat(roots.indexOf("Protection") < roots.indexOf("Hooks"), equalTo(true));
        assertThat(roots.indexOf("Hooks") < roots.indexOf("Email"), equalTo(true));
    }

    @Test
    void shouldKeepLegacyPathsAndAddSectionHeaders() {
        // given / when
        ConfigurationData data = AuthMeSettingsRetriever.buildConfigurationData();
        List<String> paths = new ArrayList<>();
        for (Property<?> property : data.getProperties()) {
            paths.add(property.getPath());
        }

        // then: every renamed/legacy path is still present, and new headers guide the reader
        assertThat(paths, hasItem("settings.restrictions.loginTimeout"));
        assertThat(paths, hasItem("settings.sessions.timeout"));
        assertThat(paths, hasItem("DataSource.mySQLDatabase"));
        assertThat(paths, hasItem("settings.registration.type"));
        assertThat(data.getCommentsForSection("settings.sessions"),
            hasItem(stringContainsInOrder(Arrays.asList("SESSIONS", "IP-based"))));
        assertThat(data.getCommentsForSection("DataSource"),
            hasItem(stringContainsInOrder(Arrays.asList("DATABASE", "column mapping"))));
    }

    @Test
    void shouldLoadDocumentedDefaultsFromEmptyConfig(@TempDir Path tempDir) throws IOException {
        // given: a real, empty YAML file backed by the live configuration data
        Path configFile = Files.createFile(tempDir.resolve("config.yml"));
        SettingsManager settings = SettingsManagerBuilder.withYamlFile(configFile.toFile())
            .configurationData(AuthMeSettingsRetriever.buildConfigurationData())
            .create();

        // then: absent keys resolve to the defaults declared in the settings holders
        assertThat(settings.getProperty(SecuritySettings.STOP_SERVER_ON_PROBLEM), equalTo(true));
        assertThat(settings.getProperty(SecuritySettings.CHANGE_PASSWORD_EMAIL_VERIFICATION_REQUIRED), equalTo(true));
        assertThat(settings.getProperty(PluginSettings.MINIMESSAGE_ENABLED), equalTo(false));
        assertThat(settings.getProperty(PluginSettings.MESSAGES_LANGUAGE), equalTo("en"));
        assertThat(settings.getProperty(PluginSettings.SESSIONS_TIMEOUT), equalTo(10));
    }
}
