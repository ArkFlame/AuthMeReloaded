package fr.xephi.authme.velocity;
import fr.xephi.authme.proxy.ProxyHmacSecretMigrationService;
import fr.xephi.authme.velocity.config.VelocityConfigProperties;
class HmacSecretMigrationService extends ProxyHmacSecretMigrationService {
    HmacSecretMigrationService() {
        super(VelocityConfigProperties.PROXY_SHARED_SECRET);
    }
}
