package tools.utils;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Loads YAML files with explicit errors for unreadable or malformed input.
 * <p>
 * {@link YamlConfiguration#loadConfiguration(File)} swallows both IO and parse errors and returns an empty
 * configuration, which makes a broken file look like one where every key is missing. Loading the contents
 * ourselves lets the message and help verification tools report the actual cause.
 */
public final class YamlFileLoader {

    private YamlFileLoader() {
    }

    /**
     * Reads and parses the given YAML file.
     *
     * @param file the file to load
     * @return the parsed configuration
     * @throws IllegalStateException if the file cannot be read or contains malformed YAML
     */
    public static FileConfiguration load(File file) {
        String contents;
        try {
            contents = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read YAML file '" + file + "': " + e.getMessage(), e);
        }

        YamlConfiguration configuration = new YamlConfiguration();
        try {
            configuration.loadFromString(contents);
        } catch (InvalidConfigurationException e) {
            throw new IllegalStateException("Could not parse YAML file '" + file
                + "' (malformed YAML, not a missing-key problem): " + e.getMessage(), e);
        }
        return configuration;
    }
}
