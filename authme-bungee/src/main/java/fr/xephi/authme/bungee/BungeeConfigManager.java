package fr.xephi.authme.bungee;

import ch.jalu.configme.SettingsManager;
import ch.jalu.configme.SettingsManagerBuilder;
import fr.xephi.authme.bungee.config.BungeeConfigProperties;
import fr.xephi.authme.proxy.ProxySharedSecretValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class BungeeConfigManager {

    private final SettingsManager settingsManager;

    BungeeConfigManager(Path dataDirectory) {
        try {
            Files.createDirectories(dataDirectory);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create AuthMe Bungee data directory", e);
        }

        this.settingsManager = SettingsManagerBuilder.withYamlFile(dataDirectory.resolve("config.yml").toFile())
            .configurationData(BungeeConfigProperties.class)
            .migrationService(new HmacSecretMigrationService())
            .create();
    }

    BungeeProxyConfiguration getConfiguration() {
        return BungeeProxyConfiguration.from(settingsManager);
    }

    /** Startup problems with the proxy shared secret; empty when it is acceptable. */
    List<String> sharedSecretErrors() {
        return ProxySharedSecretValidator.validate(BungeeConfigProperties.PROXY_SHARED_SECRET.getPath(),
            getConfiguration().sharedSecret());
    }

    BungeeProxyConfiguration reload() {
        settingsManager.reload();
        return getConfiguration();
    }
}
