package fr.xephi.authme.task.purge;

import ch.jalu.configme.properties.Property;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.service.PluginHookService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PurgeSettings;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;

import javax.inject.Inject;
import java.io.File;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static fr.xephi.authme.util.FileUtils.makePath;

/**
 * Executes the purge operations.
 */
public class PurgeExecutor {

    private static final String[] INVENTORY_FILE_SUFFIXES = {"_creative.yml", "_adventure.yml", ".yml"};

    private static final FileTarget ESSENTIALS = new FileTarget(
        PurgeSettings.REMOVE_ESSENTIALS_FILES, "EssentialsFiles", ".yml", null);
    private static final FileTarget PLAYER_DAT = new FileTarget(
        PurgeSettings.REMOVE_PLAYER_DAT, ".dat Files", ".dat", null);
    private static final FileTarget LIMITED_CREATIVE = new FileTarget(
        PurgeSettings.REMOVE_LIMITED_CREATIVE_INVENTORIES,
        "LimitedCreative Survival, Creative and Adventure files", null, PurgeExecutor::inventoryOwner);
    private static final FileTarget ANTI_XRAY = new FileTarget(
        PurgeSettings.REMOVE_ANTI_XRAY_FILE, "AntiXRayData Files", null, Function.identity());

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(PurgeExecutor.class);

    @Inject
    private Settings settings;

    @Inject
    private DataSource dataSource;

    @Inject
    private PermissionsManager permissionsManager;

    @Inject
    private PluginHookService pluginHookService;

    @Inject
    private Server server;

    /**
     * Describes a file-based purge target: a UUID-keyed folder needs only one direct lookup per
     * player, a name-keyed folder needs a single directory scan with the given name extractor.
     */
    private static final class FileTarget {
        private final Property<Boolean> setting;
        private final String description;
        private final String extension;
        private final Function<String, String> nameExtractor;

        FileTarget(Property<Boolean> setting, String description, String extension,
                   Function<String, String> nameExtractor) {
            this.setting = setting;
            this.description = description;
            this.extension = extension;
            this.nameExtractor = nameExtractor;
        }
    }

    /**
     * Performs the purge operations, i.e. deletes data and removes the files associated with the given
     * players and names. One failing target must not skip the remaining targets.
     *
     * @param players the players to purge
     * @param names   names to purge
     */
    public void executePurge(Collection<OfflinePlayer> players, Collection<String> names) {
        executeSafely("AuthMe accounts", () -> purgeFromAuthMe(names));
        executeSafely("Essentials data", () -> purgeEssentials(players));
        executeSafely("player data files", () -> purgeDat(players));
        executeSafely("LimitedCreative data", () -> purgeLimitedCreative(names));
        executeSafely("AntiXRay data", () -> purgeAntiXray(names));
        executeSafely("permissions", () -> purgePermissions(players));
    }

    private void executeSafely(String target, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            logger.logException("Could not purge " + target, e);
        }
    }

    /**
     * Purges data from the AntiXray plugin.
     *
     * @param cleared the players whose data should be cleared
     */
    synchronized void purgeAntiXray(Collection<String> cleared) {
        if (!settings.getProperty(ANTI_XRAY.setting)) {
            return;
        }
        purgeFiles(ANTI_XRAY, new File(makePath(".", "plugins", "AntiXRayData", "PlayerData")), null, cleared);
    }

    /**
     * Deletes the given accounts from AuthMe. {@link DataSource#purgeRecords} neither returns the
     * number of removed rows nor distinguishes names without an account, so the number requested,
     * the number that had an account and the number skipped are reported separately instead of
     * claiming a deleted count that the API cannot provide.
     *
     * @param names the name of the accounts to delete
     */
    synchronized void purgeFromAuthMe(Collection<String> names) {
        int requested = names.size();
        int withAccount = 0;
        boolean lookupFailed = false;
        for (String name : names) {
            try {
                if (name != null && dataSource.isAuthAvailable(name)) {
                    withAccount++;
                }
            } catch (RuntimeException e) {
                lookupFailed = true;
                break;
            }
        }

        try {
            dataSource.purgeRecords(names);
        } catch (RuntimeException e) {
            logger.warning("Requested purge of " + requested + " user account(s): deletion failed; "
                + withAccount + " account(s) were present and could not be removed");
            throw e;
        }

        if (lookupFailed) {
            logger.warning("Requested purge of " + requested
                + " user account(s): could not determine how many accounts existed");
        } else {
            logger.info(ChatColor.GOLD + "Requested purge of " + requested + " user account(s): "
                + withAccount + " had an account and were submitted for deletion, "
                + (requested - withAccount) + " skipped (no account found)");
        }
    }

    /**
     * Purges data from the LimitedCreative plugin.
     *
     * @param cleared the players whose data should be cleared
     */
    synchronized void purgeLimitedCreative(Collection<String> cleared) {
        if (!settings.getProperty(LIMITED_CREATIVE.setting)) {
            return;
        }
        purgeFiles(LIMITED_CREATIVE, new File(makePath(".", "plugins", "LimitedCreative", "inventories")),
            null, cleared);
    }

    private void logRemovedFiles(int count, String description) {
        logger.info("AutoPurge: Removed " + count + " " + description);
    }

    /**
     * Deletes the files of one target. UUID-keyed targets use a direct lookup per player;
     * name-keyed targets scan the folder once and compare lowercased names.
     *
     * @return the number of files actually deleted
     */
    private void purgeFiles(FileTarget target, File folder, Collection<OfflinePlayer> players,
                            Collection<String> names) {
        if (folder == null || !folder.isDirectory()) {
            return;
        }
        int deleted = target.extension != null
            ? deletePlayerFiles(players, folder, target.extension)
            : deleteFilesMatching(folder, names, target.nameExtractor);
        logRemovedFiles(deleted, target.description);
    }

    int deleteFilesMatching(File folder, Collection<String> names,
                            Function<String, String> nameExtractor) {
        if (names.isEmpty()) {
            return 0;
        }
        Set<String> lookup = new HashSet<>(names.size() * 2);
        for (String name : names) {
            if (name != null) {
                lookup.add(name.toLowerCase(Locale.ROOT));
            }
        }
        if (lookup.isEmpty()) {
            return 0;
        }
        File[] files = folder.listFiles();
        if (files == null) {
            return 0;
        }
        int deleted = 0;
        for (File file : files) {
            // Only direct files are eligible: a directory (including a link to one) must never
            // be traversed or deleted as part of a player purge.
            if (file.isDirectory()) {
                continue;
            }
            String owner = nameExtractor.apply(file.getName());
            if (owner == null || !lookup.contains(owner.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (file.delete()) {
                deleted++;
            } else {
                logger.warning("Could not delete file '" + file + "'");
            }
        }
        return deleted;
    }

    static String inventoryOwner(String file) {
        for (String suffix : INVENTORY_FILE_SUFFIXES) {
            int idx = file.lastIndexOf(suffix);
            if (idx != -1) {
                return file.substring(0, idx);
            }
        }
        return null;
    }

    /**
     * Removes the .dat file of the given players.
     *
     * @param cleared list of players to clear
     */
    synchronized void purgeDat(Collection<OfflinePlayer> cleared) {
        if (!settings.getProperty(PLAYER_DAT.setting)) {
            return;
        }
        File dataFolder = new File(server.getWorldContainer(),
            makePath(settings.getProperty(PurgeSettings.DEFAULT_WORLD), "players"));
        purgeFiles(PLAYER_DAT, dataFolder, cleared, null);
    }

    /**
     * Removes the Essentials userdata file of each given player.
     *
     * @param cleared list of players to clear
     */
    synchronized void purgeEssentials(Collection<OfflinePlayer> cleared) {
        if (!settings.getProperty(PurgeSettings.REMOVE_ESSENTIALS_FILES)) {
            return;
        }
        File essentialsDataFolder = pluginHookService.getEssentialsDataFolder();
        if (essentialsDataFolder == null) {
            logger.info("Cannot purge Essentials: plugin is not loaded");
            return;
        }
        purgeFiles(ESSENTIALS, new File(essentialsDataFolder, "userdata"), cleared, null);
    }

    /**
     * Removes permission data (groups a user belongs to) for the given players.
     *
     * @param cleared the players to remove data for
     */
    synchronized void purgePermissions(Collection<OfflinePlayer> cleared) {
        if (!settings.getProperty(PurgeSettings.REMOVE_PERMISSIONS)) {
            return;
        }

        int removed = 0;
        for (OfflinePlayer offlinePlayer : cleared) {
            if (!permissionsManager.loadUserData(offlinePlayer)) {
                logger.warning("Unable to purge the permissions of user " + offlinePlayer + "!");
                continue;
            }
            permissionsManager.removeAllGroups(offlinePlayer);
            removed++;
        }

        logger.info("AutoPurge: Removed permissions from " + removed + " player(s).");
    }

    private int deletePlayerFiles(Collection<OfflinePlayer> players, File folder, String extension) {
        int deleted = 0;
        for (OfflinePlayer player : players) {
            UUID id = player.getUniqueId();
            if (id == null) {
                continue;
            }
            File file = new File(folder, id + extension);
            if (!file.isFile()) {
                continue;
            }
            if (file.delete()) {
                deleted++;
            } else {
                logger.warning("Could not delete file '" + file + "'");
            }
        }
        return deleted;
    }
}
