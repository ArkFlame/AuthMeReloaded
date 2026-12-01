package fr.xephi.authme.listener;

import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.permission.PlayerStatePermission;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.audience.Audience;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import javax.inject.Inject;
import java.util.function.Predicate;

/**
 * Shared async chat listener logic for Paper-derived platforms. All chat handling lives here so that
 * the Paper and Folia listeners only have to extend this class to be registered on their platform.
 *
 * @see PaperChatListener
 * @see FoliaChatListener
 */
public abstract class AbstractPaperAsyncChatListener implements Listener {

    @Inject
    private Settings settings;

    @Inject
    private Messages messages;

    @Inject
    private ListenerService listenerService;

    @Inject
    private PermissionsManager permissionsManager;

    // Held as a field so the hot chat path does not allocate a capturing predicate for every event.
    private final Predicate<Audience> unauthenticatedViewer =
        viewer -> viewer instanceof Player p && listenerService.shouldCancelEvent(p);

    @EventHandler(ignoreCancelled = true, priority = EventPriority.LOWEST)
    public void onPlayerChat(AsyncChatEvent event) {
        if (settings.getProperty(RestrictionSettings.ALLOW_CHAT)) {
            return;
        }

        Player player = event.getPlayer();
        if (listenerService.shouldCancelEvent(player)
            && !permissionsManager.hasPermission(player, PlayerStatePermission.ALLOW_CHAT_BEFORE_LOGIN)) {
            event.setCancelled(true);
            messages.send(player, MessageKey.DENIED_CHAT);
            return;
        }

        if (settings.getProperty(RestrictionSettings.HIDE_CHAT)) {
            event.viewers().removeIf(unauthenticatedViewer);
            if (event.viewers().isEmpty()) {
                event.setCancelled(true);
            }
        }
    }
}
