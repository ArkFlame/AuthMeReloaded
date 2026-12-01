package fr.xephi.authme;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Consistency test for the CodeClimate configuration file.
 */
class CodeClimateConfigTest {

    private static final String CONFIG_FILE = ".codeclimate.yml";

    @Test
    void shouldHaveExistingClassesInExclusions() {
        // given
        Path root = TestHelper.findProjectRoot();
        FileConfiguration configuration = YamlConfiguration.loadConfiguration(root.resolve(CONFIG_FILE).toFile());
        List<String> excludePaths = configuration.getStringList("exclude_patterns");

        // then
        assertThat(excludePaths, not(empty()));
        assertThat("Expected an exclusion for test classes",
            excludePaths.removeIf("src/test/java/**/*Test.java"::equals), equalTo(true));
        // Exclusion patterns are relative to the core module, but stay valid if Maven runs from the root.
        Path moduleRoot = root.resolve("authme-core");
        for (String path : excludePaths) {
            if (!Files.exists(moduleRoot.resolve(path)) && !Files.exists(root.resolve(path))) {
                fail("Path '" + path + "' does not exist!");
            }
        }
    }
}
