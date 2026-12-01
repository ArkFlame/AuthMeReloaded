package fr.xephi.authme.platform;

import fr.xephi.authme.AuthMe;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;

import javax.inject.Inject;

/**
 * Releases the pending teleport futures of the platform adapter when the plugin is disabled, so an
 * aborted startup does not keep captured {@code Player}/{@code Location} references alive. The
 * adapter shutdown is idempotent, so the proxy auto-login listener may call it as well.
 */
public class PaperTeleportShutdownListener implements Listener {

    private final AuthMe plugin;
    private final AbstractPaperPlatformAdapter adapter;

    @Inject
    PaperTeleportShutdownListener(AuthMe plugin, TeleportAdapter teleportAdapter) {
        this.plugin = plugin;
        this.adapter = teleportAdapter instanceof AbstractPaperPlatformAdapter paperAdapter ? paperAdapter : null;
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (adapter != null && event.getPlugin() == plugin) {
            adapter.shutdown();
        }
    }
}
