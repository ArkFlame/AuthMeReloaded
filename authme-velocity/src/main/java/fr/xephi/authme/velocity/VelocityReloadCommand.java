package fr.xephi.authme.velocity;

import com.velocitypowered.api.command.SimpleCommand;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.slf4j.Logger;

final class VelocityReloadCommand implements SimpleCommand {

    private final VelocityConfigManager configManager;
    private final VelocityProxyBridge proxyBridge;
    private final Logger logger;

    VelocityReloadCommand(VelocityConfigManager configManager, VelocityProxyBridge proxyBridge, Logger logger) {
        this.configManager = configManager;
        this.proxyBridge = proxyBridge;
        this.logger = logger;
    }

    @Override
    public void execute(Invocation invocation) {
        VelocityProxyConfiguration reloaded;
        try {
            reloaded = configManager.reload();
        } catch (RuntimeException e) {
            // ConfigMe throws on malformed YAML. Keep the previous configuration active instead of
            // leaving the bridge half-reset, and tell the operator what happened.
            logger.error("Failed to reload the AuthMe Velocity configuration; keeping the previous one", e);
            invocation.source().sendMessage(
                Component.text("AuthMe Velocity configuration reload failed; see the proxy console.",
                    NamedTextColor.RED));
            return;
        }
        proxyBridge.reload(reloaded);
        invocation.source().sendMessage(
            Component.text("AuthMe Velocity configuration reloaded!", NamedTextColor.GREEN));
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        return invocation.source().hasPermission("authmevelocity.reload");
    }
}
