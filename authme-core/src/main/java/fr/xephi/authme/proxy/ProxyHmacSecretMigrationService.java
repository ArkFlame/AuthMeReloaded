package fr.xephi.authme.proxy;
import ch.jalu.configme.configurationdata.ConfigurationData;
import ch.jalu.configme.migration.PlainMigrationService;
import ch.jalu.configme.properties.Property;
import ch.jalu.configme.resource.PropertyReader;
/**
 * Shared HMAC secret migration for the proxy bridges. Generates a random secret when the configured
 * one is empty; parameterised by the platform's shared-secret property so Bungee and Velocity keep
 * their own property names and defaults.
 */
public class ProxyHmacSecretMigrationService extends PlainMigrationService {
    private final Property<String> secretProperty;
    public ProxyHmacSecretMigrationService(Property<String> secretProperty) {
        this.secretProperty = secretProperty;
    }
    @Override
    protected boolean performMigrations(PropertyReader reader, ConfigurationData configurationData) {
        if (configurationData.getValue(secretProperty).isEmpty()) {
            configurationData.setValue(secretProperty, ProxyMessageSecurity.generateSecret());
            return MIGRATION_REQUIRED;
        }
        return NO_MIGRATION_NEEDED;
    }
}
