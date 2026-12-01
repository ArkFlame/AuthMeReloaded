package fr.xephi.authme.service;

import ch.jalu.injector.annotations.NoFieldScan;
import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import com.onarandombox.MultiverseCore.MultiverseCore;
import com.onarandombox.MultiverseCore.api.MVWorldManager;
import com.onarandombox.MultiverseCore.api.MultiverseWorld;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

import javax.inject.Inject;
import java.io.File;

/**
 * Hooks into third-party plugins and allows to perform actions on them.
 */
@NoFieldScan
public class PluginHookService {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(PluginHookService.class);
    private final PluginManager pluginManager;
    private volatile Essentials essentials;
    private volatile Plugin cmi;
    private volatile MultiverseCore multiverse;

    /**
     * Constructor.
     *
     * @param pluginManager The server's plugin manager
     */
    @Inject
    public PluginHookService(PluginManager pluginManager) {
        this.pluginManager = pluginManager;
        tryHookToEssentials();
        tryHookToCmi();
        tryHookToMultiverse();
    }

    /**
     * Enable or disable the social spy status of the given user if Essentials is available.
     *
     * @param player The player to modify
     * @param socialSpyStatus The social spy status (enabled/disabled) to set
     */
    public void setEssentialsSocialSpyStatus(Player player, boolean socialSpyStatus) {
        Essentials hook = essentials;
        if (hook != null) {
            User user = hook.getUser(player);
            if (user != null) {
                user.setSocialSpyEnabled(socialSpyStatus);
            }
        }
    }

    /**
     * @return The Essentials data folder, or null if unavailable
     */
    public File getEssentialsDataFolder() {
        Essentials hook = essentials;
        return hook == null ? null : hook.getDataFolder();
    }

    /**
     * @return The CMI data folder, or null if unavailable
     */
    public File getCmiDataFolder() {
        Plugin hook = cmi;
        return hook == null ? null : hook.getDataFolder();
    }

    /**
     * Return the spawn of the given world as defined by Multiverse (if available).
     *
     * @param world The world to get the Multiverse spawn for
     * @return The spawn location from Multiverse, or null if unavailable
     */
    public Location getMultiverseSpawn(World world) {
        MultiverseCore hook = multiverse;
        if (hook == null) {
            return null;
        }
        MVWorldManager manager = hook.getMVWorldManager();
        if (world == null || manager == null || !manager.isMVWorld(world)) {
            return null;
        }
        MultiverseWorld mvWorld = manager.getMVWorld(world);
        return mvWorld == null ? null : mvWorld.getSpawnLocation();
    }

    public boolean isEssentialsAvailable() {
        return essentials != null;
    }

    public boolean isCmiAvailable() {
        return cmi != null;
    }

    public boolean isMultiverseAvailable() {
        return multiverse != null;
    }

    public synchronized void tryHookToEssentials() {
        essentials = refreshHook(essentials, "Essentials", Essentials.class);
    }

    public synchronized void tryHookToCmi() {
        cmi = refreshHook(cmi, "CMI", Plugin.class);
    }

    public synchronized void tryHookToMultiverse() {
        multiverse = refreshHook(multiverse, "Multiverse-Core", MultiverseCore.class);
    }

    public synchronized void unhookEssentials() {
        essentials = null;
    }

    public synchronized void unhookCmi() {
        cmi = null;
    }

    public synchronized void unhookMultiverse() {
        multiverse = null;
    }

    /**
     * Returns the current hook if it still matches the enabled plugin, or resolves it anew. A disabled
     * or replaced plugin clears the hook so no stale plugin reference is kept across reloads.
     *
     * @param current the currently cached hook, or null
     * @param name the plugin name
     * @param clazz the type the plugin must have
     * @param <T> the hook type
     * @return the hook, or null if the plugin is unavailable
     */
    private <T extends Plugin> T refreshHook(T current, String name, Class<T> clazz) {
        try {
            if (!pluginManager.isPluginEnabled(name)) {
                return null;
            }
            Plugin plugin = pluginManager.getPlugin(name);
            if (plugin == current) {
                return current;
            }
            if (plugin == null) {
                logger.warning("Plugin " + name + " is enabled but could not be retrieved");
                return null;
            }
            T hook = clazz.cast(plugin);
            logger.info("Hooked successfully into " + name);
            return hook;
        } catch (Exception | LinkageError e) {
            logger.warning("Could not hook into " + name + ": " + e);
            return null;
        }
    }
}
