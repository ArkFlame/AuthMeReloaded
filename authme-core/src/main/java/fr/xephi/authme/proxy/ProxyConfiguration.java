package fr.xephi.authme.proxy;

import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Immutable, platform-neutral proxy settings shared by the Bungee and Velocity bridges. */
public class ProxyConfiguration {

    private final Set<String> authServers;
    private final boolean allServersAreAuthServers;
    private final boolean commandsRequireAuth;
    private final Set<String> commandWhitelist;
    private final boolean chatRequiresAuth;
    private final boolean serverSwitchRequiresAuth;
    private final String serverSwitchKickMessage;
    private final boolean autoLoginEnabled;
    private final boolean sendOnLogoutEnabled;
    private final String sendOnLogoutTarget;
    private final String loginServer;
    private final String sharedSecret;
    private final boolean keepOfflineUuidCompatibility;

    public ProxyConfiguration(Collection<String> authServers, boolean allServersAreAuthServers,
                              boolean commandsRequireAuth, Collection<String> commandWhitelist,
                              boolean chatRequiresAuth, boolean serverSwitchRequiresAuth,
                              String serverSwitchKickMessage, boolean autoLoginEnabled,
                              boolean sendOnLogoutEnabled, String sendOnLogoutTarget,
                              String loginServer, String sharedSecret,
                              boolean keepOfflineUuidCompatibility) {
        this.authServers = normalizeAndCollect(authServers, ProxyConfiguration::normalizeServerName);
        this.allServersAreAuthServers = allServersAreAuthServers;
        this.commandsRequireAuth = commandsRequireAuth;
        this.commandWhitelist = normalizeAndCollect(commandWhitelist, ProxyConfiguration::normalizeCommandAlias);
        this.chatRequiresAuth = chatRequiresAuth;
        this.serverSwitchRequiresAuth = serverSwitchRequiresAuth;
        this.serverSwitchKickMessage = serverSwitchKickMessage;
        this.autoLoginEnabled = autoLoginEnabled;
        this.sendOnLogoutEnabled = sendOnLogoutEnabled;
        this.sendOnLogoutTarget = normalizeServerName(sendOnLogoutTarget);
        this.loginServer = normalizeServerName(loginServer);
        this.sharedSecret = sharedSecret;
        this.keepOfflineUuidCompatibility = keepOfflineUuidCompatibility;
    }

    public Set<String> authServers() { return authServers; }

    public boolean allServersAreAuthServers() { return allServersAreAuthServers; }

    public boolean commandsRequireAuth() { return commandsRequireAuth; }

    public boolean chatRequiresAuth() { return chatRequiresAuth; }

    public boolean serverSwitchRequiresAuth() { return serverSwitchRequiresAuth; }

    public String serverSwitchKickMessage() { return serverSwitchKickMessage; }

    public boolean autoLoginEnabled() { return autoLoginEnabled; }

    public boolean sendOnLogoutEnabled() { return sendOnLogoutEnabled; }

    public String sendOnLogoutTarget() { return sendOnLogoutTarget; }

    public String loginServer() { return loginServer; }

    public String sharedSecret() { return sharedSecret; }

    public boolean keepOfflineUuidCompatibility() { return keepOfflineUuidCompatibility; }

    /** Checks an auth server by its already platform-specific name; normalized internally. */
    public boolean isAuthServer(String serverName) {
        return allServersAreAuthServers || authServers.contains(normalizeServerName(serverName));
    }

    public boolean isWhitelistedCommand(String command) {
        return commandWhitelist.contains(normalizeCommandAlias(command));
    }

    public static String normalizeCommandAlias(String command) {
        String trimmedCommand = command.trim();
        if (trimmedCommand.isEmpty()) {
            return "";
        }
        int firstWhitespace = trimmedCommand.indexOf(' ');
        String commandAlias = firstWhitespace >= 0 ? trimmedCommand.substring(0, firstWhitespace) : trimmedCommand;
        return (commandAlias.startsWith("/") ? commandAlias : "/" + commandAlias).toLowerCase(Locale.ROOT);
    }

    /** Normalizes a collection of values, dropping empty results. */
    private static Set<String> normalizeAndCollect(Collection<String> values, Function<String, String> normalizer) {
        return Collections.unmodifiableSet(values.stream()
            .map(normalizer)
            .filter(value -> !value.isEmpty())
            .collect(Collectors.toSet()));
    }

    private static String normalizeServerName(String serverName) { return serverName.trim().toLowerCase(Locale.ROOT); }
}
