package fr.xephi.authme.service;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.limbo.LimboPlayer;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.events.AbstractTeleportEvent;
import fr.xephi.authme.events.AuthMeTeleportEvent;
import fr.xephi.authme.events.FirstSpawnTeleportEvent;
import fr.xephi.authme.events.SpawnTeleportEvent;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.platform.TeleportAdapter;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SpawnLoader;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import javax.annotation.PostConstruct;
import javax.inject.Inject;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static fr.xephi.authme.settings.properties.RestrictionSettings.TELEPORT_UNAUTHED_TO_SPAWN;

/**
 * Handles teleportation (placement of player to spawn).
 */
public class TeleportationService implements Reloadable {
    
    private final ConsoleLogger logger = ConsoleLoggerFactory.get(TeleportationService.class);

    @Inject
    private Settings settings;

    @Inject
    private BukkitService bukkitService;

    @Inject
    private SpawnLoader spawnLoader;

    @Inject
    private PlayerCache playerCache;

    @Inject
    private DataSource dataSource;

    @Inject
    private TeleportAdapter teleportAdapter;

    private volatile Set<String> spawnOnLoginWorlds;
    private static final int MAX_PRELOADED_STATUSES = 1024;
    private static final int MAX_ORIGINAL_JOIN_LOCATIONS = 1024;
    // Insertion-ordered so the cap evicts the oldest entry and never a player who is still joining.
    private final Map<String, Boolean> preloadedAuthStatus =
        Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, Location> originalJoinLocations =
        Collections.synchronizedMap(new LinkedHashMap<>());

    TeleportationService() {
    }

    @PostConstruct
    @Override
    public void reload() {
        // Use a Set for better performance with #contains()
        spawnOnLoginWorlds = new HashSet<>(settings.getProperty(RestrictionSettings.FORCE_SPAWN_ON_WORLDS));
    }

    /**
     * Teleports the player according to the settings when he joins.
     *
     * @param player the player to process
     */
    public void teleportOnJoin(final Player player) {
        if (!settings.getProperty(RestrictionSettings.NO_TELEPORT)
            && settings.getProperty(TELEPORT_UNAUTHED_TO_SPAWN)
            && !isUnregisteredWithOptionalAuth(player.getName())) {
            logger.debug("Teleport on join for player `{0}`", player.getName());
            teleportToSpawn(player, playerCache.isAuthenticated(player.getName()));
        }
    }

    /**
     * Returns the player's custom on join location.
     *
     * @param player the player to process
     *
     * @return the custom spawn location, null if the player should spawn at the original location
     */
    public Location prepareOnJoinSpawnLocation(final Player player) {
        return prepareOnJoinSpawnLocation(player, null);
    }

    /**
     * Returns the player's custom on join location and stores the original spawn location for later restoration.
     *
     * @param player the player to process
     * @param originalLocation the server-selected spawn location before AuthMe modifies it
     * @return the custom spawn location, null if the player should spawn at the original location
     */
    public Location prepareOnJoinSpawnLocation(final Player player, final Location originalLocation) {
        rememberOriginalJoinLocation(player.getName(), originalLocation);
        if (shouldApplyOnJoinSpawnLocation(player.getName())) {
            final Location location = spawnLoader.getSpawnLocation(player);

            SpawnTeleportEvent event = new SpawnTeleportEvent(player, location,
                playerCache.isAuthenticated(player.getName()));
            bukkitService.callEvent(event);
            if (!isEventValid(event)) {
                return null;
            }

            logger.debug("Returning custom location for join event for player `{0}`", player.getName());
            return event.getTo();
        }
        return null;
    }

    /**
     * Returns the player's custom on join location without requiring a {@link Player} instance.
     * Intended for platform hooks that run before the player object is available.
     *
     * @param playerName the player's name
     * @param world the world the player is about to join in
     * @return the custom spawn location, null if the player should spawn at the original location
     */
    public Location prepareOnJoinSpawnLocation(String playerName, World world) {
        if (!shouldApplyOnJoinSpawnLocation(playerName) || world == null) {
            return null;
        }
        logger.debug("Returning custom location for async join event for player `{0}`", playerName);
        return getSpawnLocation(playerName, world);
    }

    /**
     * Returns the player's custom on join location without requiring a {@link Player} instance and stores the
     * original spawn location for later restoration.
     *
     * @param playerName the player's name
     * @param originalLocation the server-selected spawn location before AuthMe modifies it
     * @return the custom spawn location, null if the player should spawn at the original location
     */
    public Location prepareOnJoinSpawnLocation(String playerName, Location originalLocation) {
        rememberOriginalJoinLocation(playerName, originalLocation);
        return prepareOnJoinSpawnLocation(playerName,
            originalLocation == null ? null : originalLocation.getWorld());
    }

    /**
     * Teleports the player to the first spawn if he is new and the first spawn is configured.
     *
     * @param player the player to process
     */
    public void teleportNewPlayerToFirstSpawn(final Player player) {
        if (settings.getProperty(RestrictionSettings.NO_TELEPORT)) {
            return;
        }

        Location firstSpawn = spawnLoader.getFirstSpawn();
        if (firstSpawn != null && (!player.hasPlayedBefore() || !isRegistered(player.getName()))) {
            logger.debug("Attempting to teleport player `{0}` to first spawn", player.getName());
            performTeleportation(player, new FirstSpawnTeleportEvent(player, firstSpawn));
        }
    }

    /**
     * Teleports the player according to the settings after having successfully logged in.
     *
     * @param player the player
     * @param auth corresponding PlayerAuth object
     * @param limbo corresponding LimboPlayer object
     */
    public void teleportOnLogin(final Player player, PlayerAuth auth, LimboPlayer limbo) {
        if (settings.getProperty(RestrictionSettings.NO_TELEPORT)) {
            return;
        }

        Location joinLocation = resolveJoinLocation(player, limbo);
        String worldName = joinLocation == null || joinLocation.getWorld() == null
            ? null : joinLocation.getWorld().getName();
        // The limbo location may have been moved to the spawn world while unauthenticated,
        // so prefer the stored quit world when it is a real quit location (not the schema default).
        if (auth.getWorld() != null && !hasDefaultStoredQuitLocation(auth)) {
            worldName = auth.getWorld();
        }

        // worldName is the world the player was in before any AuthMe teleportation
        if (mustForceSpawnAfterLogin(worldName)) {
            logger.debug("Teleporting `{0}` to spawn because of 'force-spawn after login'", player.getName());
            teleportToSpawn(player, true);
        } else if (settings.getProperty(TELEPORT_UNAUTHED_TO_SPAWN)) {
            teleportAfterLoginToSpawn(player, auth, joinLocation);
        }
    }

    /**
     * Resolves the location the player joined at, preferring the limbo location and falling back to the
     * remembered original join location.
     */
    private Location resolveJoinLocation(Player player, LimboPlayer limbo) {
        // #856: If LimboPlayer comes from a persisted file, the Location might be null.
        // getLocation() clones, so read it once instead of cloning a discarded first result.
        Location limboLocation = limbo == null ? null : limbo.getLocation();
        return limboLocation != null ? limboLocation : peekOriginalJoinLocation(player.getName());
    }

    private void teleportAfterLoginToSpawn(Player player, PlayerAuth auth, Location joinLocation) {
        if (settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)) {
            teleportUsingStoredQuitLocation(player, auth, joinLocation);
        } else if (joinLocation != null) {
            logger.debug("Teleporting `{0}` after login, based on the remembered join location", player.getName());
            performTeleportation(player, new AuthMeTeleportEvent(player, joinLocation));
        }
    }

    private void teleportUsingStoredQuitLocation(Player player, PlayerAuth auth, Location joinLocation) {
        Location location = buildLocationFromAuth(player, auth);
        if (shouldUseJoinLocationAsFallback(auth, joinLocation)) {
            logger.debug("Teleporting `{0}` after login, based on the remembered join location",
                player.getName());
            location = joinLocation;
        } else if (hasDefaultStoredQuitLocation(auth)) {
            logger.debug("Skipping teleport of `{0}` after login: no real quit location saved (resetpos sentinel)",
                player.getName());
            return;
        } else {
            logger.debug("Teleporting `{0}` after login, based on the player auth", player.getName());
        }
        if (hasSamePositionAndWorld(location, player.getLocation())) {
            logger.debug("Skipping teleport of `{0}` after login because the player is already there",
                player.getName());
            return;
        }
        performTeleportation(player, new AuthMeTeleportEvent(player, location));
    }

    /**
     * Caches the player's registration status from the async pre-login event to avoid a blocking
     * DB call on the main thread later. Must be cleared with {@link #clearPreloadedAuthStatus}.
     *
     * @param name the player name (case-insensitive)
     * @param isRegistered whether the player has an account
     */
    public void preloadAuthStatus(String name, boolean isRegistered) {
        String normalizedName = normalizePlayerName(name);
        if (normalizedName != null) {
            // Connections kicked after pre-login never reach onPlayerJoin; cap the map so they cannot pile up.
            // Insertion order evicts the oldest entry, so a player who is still joining keeps their status.
            putBounded(preloadedAuthStatus, normalizedName, isRegistered, MAX_PRELOADED_STATUSES);
        }
    }

    /** Inserts {@code key} as the newest entry and drops the oldest one once the cap is exceeded. */
    private static <V> void putBounded(Map<String, V> map, String key, V value, int maxSize) {
        synchronized (map) {
            map.remove(key);
            map.put(key, value);
            if (map.size() > maxSize) {
                Iterator<String> iterator = map.keySet().iterator();
                if (iterator.hasNext()) {
                    iterator.next();
                    iterator.remove();
                }
            }
        }
    }

    /**
     * Clears the pre-loaded registration status for the given player after it has been consumed.
     *
     * @param name the player name
     */
    public void clearPreloadedAuthStatus(String name) {
        String normalizedName = normalizePlayerName(name);
        if (normalizedName != null) {
            preloadedAuthStatus.remove(normalizedName);
        }
    }

    /**
     * Stores the server-selected join location before AuthMe redirects the player to its configured spawn.
     *
     * @param name the player name
     * @param location the original join location
     */
    public void rememberOriginalJoinLocation(String name, Location location) {
        String normalizedName = normalizePlayerName(name);
        if (normalizedName == null) {
            return;
        }
        if (location == null || location.getWorld() == null) {
            clearOriginalJoinLocation(normalizedName);
            return;
        }
        // Players kicked before their join is finalized would otherwise leave entries forever.
        // Evict the oldest entry so a joining player's location is never the victim.
        putBounded(originalJoinLocations, normalizedName, location.clone(), MAX_ORIGINAL_JOIN_LOCATIONS);
    }

    /**
     * Returns the remembered original join location without consuming it.
     *
     * @param name the player name
     * @return the remembered location, or null if none exists
     */
    public Location peekOriginalJoinLocation(String name) {
        String normalizedName = normalizePlayerName(name);
        return normalizedName == null ? null : originalJoinLocations.get(normalizedName);
    }

    /**
     * Returns and clears the remembered original join location for the player.
     *
     * @param name the player name
     * @param fallback the location to return if no join location was remembered
     * @return the remembered location, or the fallback if absent
     */
    public Location consumeOriginalJoinLocation(String name, Location fallback) {
        String normalizedName = normalizePlayerName(name);
        if (normalizedName == null) {
            return fallback;
        }
        Location location = originalJoinLocations.remove(normalizedName);
        return location != null ? location : fallback;
    }

    /**
     * Clears the remembered original join location for the given player.
     *
     * @param name the player name
     */
    public void clearOriginalJoinLocation(String name) {
        String normalizedName = normalizePlayerName(name);
        if (normalizedName != null) {
            originalJoinLocations.remove(normalizedName);
        }
    }

    private boolean shouldApplyOnJoinSpawnLocation(String playerName) {
        return !settings.getProperty(RestrictionSettings.NO_TELEPORT)
            && settings.getProperty(TELEPORT_UNAUTHED_TO_SPAWN)
            && !isUnregisteredWithOptionalAuth(playerName);
    }

    private boolean isUnregisteredWithOptionalAuth(String playerName) {
        return !settings.getProperty(RegistrationSettings.FORCE)
            && playerName != null
            && !isRegistered(playerName);
    }

    private boolean mustForceSpawnAfterLogin(String worldName) {
        return worldName != null && settings.getProperty(RestrictionSettings.FORCE_SPAWN_LOCATION_AFTER_LOGIN)
            && spawnOnLoginWorlds.contains(worldName);
    }

    private static boolean shouldUseJoinLocationAsFallback(PlayerAuth auth, Location joinLocation) {
        return joinLocation != null
            && hasDefaultStoredQuitLocation(auth)
            && !matchesStoredQuitLocation(auth, joinLocation);
    }

    private Location buildLocationFromAuth(Player player, PlayerAuth auth) {
        World world = bukkitService.getWorld(auth.getWorld());
        return new Location(world == null ? player.getWorld() : world, auth.getQuitLocX(), auth.getQuitLocY(),
            auth.getQuitLocZ(), auth.getYaw(), auth.getPitch());
    }

    private static boolean hasDefaultStoredQuitLocation(PlayerAuth auth) {
        return auth != null
            && Double.compare(auth.getQuitLocX(), 0.0) == 0
            && Double.compare(auth.getQuitLocY(), 0.0) == 0
            && Double.compare(auth.getQuitLocZ(), 0.0) == 0
            && "world".equals(auth.getWorld());
    }

    private static boolean matchesStoredQuitLocation(PlayerAuth auth, Location location) {
        return location != null && location.getWorld() != null
            && Double.compare(auth.getQuitLocX(), location.getX()) == 0
            && Double.compare(auth.getQuitLocY(), location.getY()) == 0
            && Double.compare(auth.getQuitLocZ(), location.getZ()) == 0
            && auth.getWorld().equals(location.getWorld().getName());
    }

    private static String normalizePlayerName(String name) {
        return name == null ? null : name.toLowerCase(Locale.ROOT);
    }

    private static boolean hasSamePositionAndWorld(Location first, Location second) {
        return first != null && second != null
            && Double.compare(first.getX(), second.getX()) == 0
            && Double.compare(first.getY(), second.getY()) == 0
            && Double.compare(first.getZ(), second.getZ()) == 0
            && first.getWorld() == second.getWorld();
    }

    private void teleportToSpawn(final Player player, final boolean isAuthenticated) {
        final Location spawnLoc = getSpawnLocation(player);
        performTeleportation(player, new SpawnTeleportEvent(player, spawnLoc, isAuthenticated));
    }

    /**
     * Returns the spawn location for the player. For players who have never played on the server before,
     * the AuthMe first spawn takes precedence over the regular spawn when AuthMe has priority.
     *
     * @param player the player to spawn
     * @return the location to teleport to
     */
    private Location getSpawnLocation(final Player player) {
        Location firstSpawn = (!player.hasPlayedBefore() || !isRegistered(player.getName()))
            ? getFirstSpawnIfPrioritized() : null;
        return firstSpawn != null ? firstSpawn : spawnLoader.getSpawnLocation(player);
    }

    /**
     * Same as {@link #getSpawnLocation(Player)} for hooks which run before the player object exists.
     *
     * @param playerName the player's name
     * @param world the world the player is about to join in
     * @return the location to teleport to
     */
    private Location getSpawnLocation(final String playerName, final World world) {
        Location firstSpawn = !isRegistered(playerName) ? getFirstSpawnIfPrioritized() : null;
        return firstSpawn != null ? firstSpawn : spawnLoader.getSpawnLocation(world);
    }

    private Location getFirstSpawnIfPrioritized() {
        String spawnPriority = settings.getProperty(RestrictionSettings.SPAWN_PRIORITY);
        if (spawnPriority == null) {
            return spawnLoader.getFirstSpawn();
        }
        int separator = spawnPriority.indexOf(',');
        String firstPriority = (separator < 0 ? spawnPriority : spawnPriority.substring(0, separator)).trim();
        boolean useFirstSpawn = spawnPriority.trim().isEmpty() || "authme".equalsIgnoreCase(firstPriority);
        return useFirstSpawn ? spawnLoader.getFirstSpawn() : null;
    }

    private boolean isRegistered(String playerName) {
        String key = normalizePlayerName(playerName);
        if (key == null) {
            return false;
        }
        Boolean cached = preloadedAuthStatus.get(key);
        // The pre-login hook preloads the status; a miss must not block the server thread on JDBC.
        return cached != null ? cached : dataSource.isAuthAvailableCached(playerName);
    }

    /**
     * Emits the teleportation event and performs teleportation according to it (potentially modified
     * by external listeners). Note that no teleportation is performed if the event's location is empty.
     *
     * @param player the player to teleport
     * @param event  the event to emit and according to which to teleport
     */
    private void performTeleportation(final Player player, final AbstractTeleportEvent event) {
        bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () -> {
            bukkitService.callEvent(event);
            if (player.isOnline() && isEventValid(event)) {
                teleportAdapter.teleportPlayer(player, event.getTo());
            }
        });
    }

    private static boolean isEventValid(AbstractTeleportEvent event) {
        return !event.isCancelled() && event.getTo() != null && event.getTo().getWorld() != null;
    }
}
