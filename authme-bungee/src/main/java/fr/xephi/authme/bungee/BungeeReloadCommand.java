package fr.xephi.authme.bungee;

import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.TabExecutor;

import java.util.Collections;

final class BungeeReloadCommand extends Command implements TabExecutor {

    private final BungeeConfigManager configManager;
    private final BungeeProxyBridge proxyBridge;

    BungeeReloadCommand(BungeeConfigManager configManager, BungeeProxyBridge proxyBridge) {
        super("abreloadproxy", "authmebungee.reload");
        this.configManager = configManager;
        this.proxyBridge = proxyBridge;
    }

    @Override
    public void execute(CommandSender commandSender, String[] strings) {
        if (proxyBridge.reload(configManager.reload())) {
            commandSender.sendMessage(
                new ComponentBuilder("AuthMeBungee configuration reloaded!").color(ChatColor.GREEN).create()
            );
        } else {
            commandSender.sendMessage(
                new ComponentBuilder("AuthMeBungee configuration was not reloaded: the plugin is shutting down")
                    .color(ChatColor.RED).create()
            );
        }
    }

    @Override
    public Iterable<String> onTabComplete(CommandSender commandSender, String[] strings) {
        // This proxy command accepts no arguments, so there is nothing to suggest to any sender. Backend
        // /authme completions stay backend-owned: Bungee forwards tab completion for commands it has not
        // registered on the proxy (such as /authme) to the player's backend server.
        return Collections.emptyList();
    }
}
