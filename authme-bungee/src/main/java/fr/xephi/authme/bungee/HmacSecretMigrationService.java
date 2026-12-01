package fr.xephi.authme.bungee;
import fr.xephi.authme.bungee.config.BungeeConfigProperties;
import fr.xephi.authme.proxy.ProxyHmacSecretMigrationService;
class HmacSecretMigrationService extends ProxyHmacSecretMigrationService {
    HmacSecretMigrationService() {
        super(BungeeConfigProperties.PROXY_SHARED_SECRET);
    }
}
