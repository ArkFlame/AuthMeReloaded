package fr.xephi.authme.bungee;

import ch.jalu.configme.SettingsManager;
import fr.xephi.authme.bungee.config.BungeeConfigProperties;
import fr.xephi.authme.proxy.ProxyConfiguration;
import net.md_5.bungee.api.config.ServerInfo;

import java.util.Collection;

/** Bungee view of the shared {@link ProxyConfiguration}, adding a {@link ServerInfo} overload. */
final class BungeeProxyConfiguration extends ProxyConfiguration {

    BungeeProxyConfiguration(Collection<String> authServers, boolean allServersAreAuthServers,
                             boolean commandsRequireAuth, Collection<String> commandWhitelist,
                             boolean chatRequiresAuth, boolean serverSwitchRequiresAuth,
                             String serverSwitchKickMessage, boolean autoLoginEnabled,
                             boolean sendOnLogoutEnabled, String sendOnLogoutTarget,
                             String loginServer, String sharedSecret,
                             boolean keepOfflineUuidCompatibility) {
        super(authServers, allServersAreAuthServers, commandsRequireAuth, commandWhitelist,
            chatRequiresAuth, serverSwitchRequiresAuth, serverSwitchKickMessage, autoLoginEnabled,
            sendOnLogoutEnabled, sendOnLogoutTarget, loginServer, sharedSecret,
            keepOfflineUuidCompatibility);
    }

    static BungeeProxyConfiguration from(SettingsManager settingsManager) {
        return new BungeeProxyConfiguration(
            settingsManager.getProperty(BungeeConfigProperties.AUTH_SERVERS),
            settingsManager.getProperty(BungeeConfigProperties.ALL_SERVERS_ARE_AUTH_SERVERS),
            settingsManager.getProperty(BungeeConfigProperties.COMMANDS_REQUIRE_AUTH),
            settingsManager.getProperty(BungeeConfigProperties.COMMANDS_WHITELIST),
            settingsManager.getProperty(BungeeConfigProperties.CHAT_REQUIRES_AUTH),
            settingsManager.getProperty(BungeeConfigProperties.SERVER_SWITCH_REQUIRES_AUTH),
            settingsManager.getProperty(BungeeConfigProperties.SERVER_SWITCH_KICK_MESSAGE),
            settingsManager.getProperty(BungeeConfigProperties.AUTOLOGIN),
            settingsManager.getProperty(BungeeConfigProperties.ENABLE_SEND_ON_LOGOUT),
            settingsManager.getProperty(BungeeConfigProperties.SEND_ON_LOGOUT_TARGET),
            settingsManager.getProperty(BungeeConfigProperties.LOGIN_SERVER),
            settingsManager.getProperty(BungeeConfigProperties.PROXY_SHARED_SECRET),
            settingsManager.getProperty(BungeeConfigProperties.PREMIUM_KEEP_OFFLINE_UUID_COMPATIBILITY));
    }

    boolean isAuthServer(ServerInfo serverInfo) {
        return isAuthServer(serverInfo.getName());
    }
}
