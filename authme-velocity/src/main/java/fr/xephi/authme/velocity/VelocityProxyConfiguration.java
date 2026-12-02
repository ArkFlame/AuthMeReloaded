package fr.xephi.authme.velocity;

import ch.jalu.configme.SettingsManager;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import fr.xephi.authme.proxy.ProxyConfiguration;
import fr.xephi.authme.velocity.config.VelocityConfigProperties;

import java.util.Collection;

/** Velocity view of the shared {@link ProxyConfiguration}, adding a {@link RegisteredServer} overload. */
final class VelocityProxyConfiguration extends ProxyConfiguration {

    VelocityProxyConfiguration(Collection<String> authServers, boolean allServersAreAuthServers,
                               boolean serverSwitchRequiresAuth, String serverSwitchKickMessage,
                               boolean autoLoginEnabled, boolean sendOnLogoutEnabled,
                               String sendOnLogoutTarget, boolean commandsRequireAuth,
                               Collection<String> commandWhitelist, boolean chatRequiresAuth,
                               String loginServer, String sharedSecret,
                               boolean keepOfflineUuidCompatibility) {
        super(authServers, allServersAreAuthServers, commandsRequireAuth, commandWhitelist,
            chatRequiresAuth, serverSwitchRequiresAuth, serverSwitchKickMessage, autoLoginEnabled,
            sendOnLogoutEnabled, sendOnLogoutTarget, loginServer, sharedSecret,
            keepOfflineUuidCompatibility);
    }

    static VelocityProxyConfiguration from(SettingsManager settingsManager) {
        return new VelocityProxyConfiguration(
            settingsManager.getProperty(VelocityConfigProperties.AUTH_SERVERS),
            settingsManager.getProperty(VelocityConfigProperties.ALL_SERVERS_ARE_AUTH_SERVERS),
            settingsManager.getProperty(VelocityConfigProperties.SERVER_SWITCH_REQUIRES_AUTH),
            settingsManager.getProperty(VelocityConfigProperties.SERVER_SWITCH_KICK_MESSAGE),
            settingsManager.getProperty(VelocityConfigProperties.AUTOLOGIN),
            settingsManager.getProperty(VelocityConfigProperties.ENABLE_SEND_ON_LOGOUT),
            settingsManager.getProperty(VelocityConfigProperties.SEND_ON_LOGOUT_TARGET),
            settingsManager.getProperty(VelocityConfigProperties.COMMANDS_REQUIRE_AUTH),
            settingsManager.getProperty(VelocityConfigProperties.COMMANDS_WHITELIST),
            settingsManager.getProperty(VelocityConfigProperties.CHAT_REQUIRES_AUTH),
            settingsManager.getProperty(VelocityConfigProperties.LOGIN_SERVER),
            settingsManager.getProperty(VelocityConfigProperties.PROXY_SHARED_SECRET),
            settingsManager.getProperty(VelocityConfigProperties.PREMIUM_KEEP_OFFLINE_UUID_COMPATIBILITY));
    }

    boolean isAuthServer(RegisteredServer server) {
        return isAuthServer(server.getServerInfo().getName());
    }
}
