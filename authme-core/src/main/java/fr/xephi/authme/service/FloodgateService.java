package fr.xephi.authme.service;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import org.bukkit.plugin.PluginManager;

import javax.inject.Inject;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Detects Bedrock players connected through Floodgate (Geyser). Floodgate has already verified
 * their Xbox account, so they can optionally be logged in (and registered) without a password.
 * <p>
 * Floodgate is accessed by reflection so that it stays an optional, runtime-only dependency.
 */
public class FloodgateService implements SettingsDependent {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(FloodgateService.class);
    private final PluginManager pluginManager;

    // Floodgate is optional: resolve its reflective handles once, after the plugin has been detected.
    private volatile Method getInstanceMethod;
    private volatile Method isFloodgatePlayerMethod;

    // Read on every login; refresh only on reload instead of querying the settings each time.
    private volatile boolean autoLogin;
    private volatile boolean autoRegister;

    @Inject
    FloodgateService(PluginManager pluginManager, Settings settings) {
        this.pluginManager = pluginManager;
        reload(settings);
    }

    @Override
    public void reload(Settings settings) {
        autoLogin = settings.getProperty(HooksSettings.FLOODGATE_AUTO_LOGIN);
        autoRegister = settings.getProperty(HooksSettings.FLOODGATE_AUTO_REGISTER);
    }

    /**
     * Returns whether the player can be logged in automatically: the auto-login option is enabled
     * and Floodgate reports the UUID as a Bedrock player.
     *
     * @param playerId the UUID of the connecting player
     * @return true if the player should be logged in without a password
     */
    public boolean canAutoLogin(UUID playerId) {
        return autoLogin && isFloodgatePlayer(playerId);
    }

    /**
     * Returns whether an unregistered player can be registered automatically (with a random password).
     *
     * @param playerId the UUID of the connecting player
     * @return true if the player should be registered and logged in without a password
     */
    public boolean canAutoRegister(UUID playerId) {
        return autoRegister && canAutoLogin(playerId);
    }

    /**
     * Returns whether Floodgate reports the given UUID as a Bedrock player.
     *
     * @param playerId the UUID to check
     * @return true if Floodgate is installed and knows the player as a Bedrock player
     */
    public boolean isFloodgatePlayer(UUID playerId) {
        if (playerId == null || pluginManager.getPlugin("floodgate") == null) {
            return false;
        }
        try {
            Method getInstance = getInstanceMethod;
            Method isFloodgatePlayer = isFloodgatePlayerMethod;
            if (getInstance == null || isFloodgatePlayer == null) {
                Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
                isFloodgatePlayer = apiClass.getMethod("isFloodgatePlayer", UUID.class);
                getInstance = apiClass.getMethod("getInstance");
                isFloodgatePlayerMethod = isFloodgatePlayer;
                getInstanceMethod = getInstance;
            }
            return (boolean) isFloodgatePlayer.invoke(getInstance.invoke(null), playerId);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            logger.logException("Could not check Floodgate for player " + playerId + ":", e);
            return false;
        }
    }
}
