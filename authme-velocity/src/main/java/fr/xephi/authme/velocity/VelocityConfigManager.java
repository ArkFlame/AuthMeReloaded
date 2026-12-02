package fr.xephi.authme.velocity;

import ch.jalu.configme.SettingsManager;
import ch.jalu.configme.SettingsManagerBuilder;
import fr.xephi.authme.proxy.ProxySharedSecretValidator;
import fr.xephi.authme.velocity.config.VelocityConfigProperties;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class VelocityConfigManager {

    private final SettingsManager settingsManager;

    VelocityConfigManager(Path dataDirectory) {
        try {
            Files.createDirectories(dataDirectory);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create AuthMe Velocity data directory", e);
        }

        this.settingsManager = SettingsManagerBuilder.withYamlFile(dataDirectory.resolve("config.yml").toFile())
            .configurationData(VelocityConfigProperties.class)
            .migrationService(new HmacSecretMigrationService())
            .create();
    }

    VelocityProxyConfiguration getConfiguration() {
        return VelocityProxyConfiguration.from(settingsManager);
    }

    /** Startup problems with the proxy shared secret; empty when it is acceptable. */
    List<String> sharedSecretErrors() {
        return ProxySharedSecretValidator.validate(VelocityConfigProperties.PROXY_SHARED_SECRET.getPath(),
            getConfiguration().sharedSecret());
    }

    VelocityProxyConfiguration reload() {
        settingsManager.reload();
        return getConfiguration();
    }
}
