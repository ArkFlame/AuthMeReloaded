package fr.xephi.authme.listener;

import com.destroystokyo.paper.profile.PlayerProfile;
import fr.xephi.authme.service.TeleportationService;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import javax.inject.Inject;

/**
 * Shared async spawn-location listener shell for Paper-derived platforms. The event handler and the
 * bookkeeping are common to every platform; subclasses only decide how to resolve the custom location
 * for their own threading model.
 *
 * @see PaperPlayerSpawnLocationListener
 * @see FoliaPlayerSpawnLocationListener
 */
public abstract class AbstractPaperAsyncPlayerSpawnLocationListener implements Listener {

    @Inject
    protected TeleportationService teleportationService;

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerSpawn(AsyncPlayerSpawnLocationEvent event) {
        SpawnLocationTracker.markEventCalled();

        PlayerConfigurationConnection connection = event.getConnection();
        PlayerProfile profile = connection == null ? null : connection.getProfile();
        String playerName = profile == null ? null : profile.getName();
        // A nameless connection (e.g. mid-reload or shutdown) cannot be looked up; leave the default spawn.
        if (playerName == null || playerName.isEmpty()) {
            return;
        }
        Location originalSpawnLocation = event.getSpawnLocation();

        Location customSpawnLocation = determineCustomSpawnLocation(playerName, originalSpawnLocation);
        if (customSpawnLocation != null) {
            event.setSpawnLocation(customSpawnLocation);
        }
    }

    protected abstract Location determineCustomSpawnLocation(String playerName, Location originalSpawnLocation);
}
