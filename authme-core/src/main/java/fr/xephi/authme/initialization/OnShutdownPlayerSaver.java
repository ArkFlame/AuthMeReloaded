package fr.xephi.authme.initialization;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SpawnLoader;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import fr.xephi.authme.util.PlayerUtils;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Saves all players' data when the plugin shuts down.
 */
public class OnShutdownPlayerSaver {

    private static final long SAVE_WAIT_SECONDS = 5L;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(OnShutdownPlayerSaver.class);

    @Inject
    private BukkitService bukkitService;
    @Inject
    private Settings settings;
    @Inject
    private ValidationService validationService;
    @Inject
    private DataSource dataSource;
    @Inject
    private SpawnLoader spawnLoader;
    @Inject
    private PlayerCache playerCache;
    @Inject
    private LimboService limboService;

    /**
     * Saves the data of all online players. Locations are read on the calling (main) thread but their
     * JDBC writes are batched into one task on a private executor so a slow database cannot freeze
     * shutdown. The plugin scheduler is not used: {@link fr.xephi.authme.AuthMe#onDisable()} runs after
     * Bukkit disabled the plugin, so any task registered there would be rejected.
     */
    public void saveAllPlayers() {
        List<PlayerAuth> quitLocations = new ArrayList<>();
        for (Player player : bukkitService.getOnlinePlayers()) {
            try {
                savePlayer(player, quitLocations);
            } catch (RuntimeException e) {
                logger.logException("Could not save the data of '" + player.getName() + "' on shutdown:", e);
            }
        }
        if (quitLocations.isEmpty()) {
            return;
        }

        CountDownLatch finished = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "authme-shutdown-saver");
            thread.setDaemon(true);
            return thread;
        });
        try {
            executor.execute(() -> {
                try {
                    for (PlayerAuth auth : quitLocations) {
                        try {
                            dataSource.updateQuitLoc(auth);
                        } catch (RuntimeException e) {
                            logger.logException("Could not save quit location of '" + auth.getRealName()
                                + "' on shutdown:", e);
                        }
                    }
                } finally {
                    finished.countDown();
                }
            });
        } catch (RuntimeException e) {
            // A rejected task must not leave the latch un-released, otherwise shutdown blocks.
            logger.logException("Could not schedule the shutdown save task:", e);
            finished.countDown();
        } finally {
            executor.shutdown();
        }
        try {
            if (!finished.await(SAVE_WAIT_SECONDS, TimeUnit.SECONDS)) {
                logger.warning("Quit locations were not saved before shutdown within "
                    + SAVE_WAIT_SECONDS + " seconds");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            executor.shutdownNow();
        }
    }

    private void savePlayer(Player player, List<PlayerAuth> quitLocations) {
        String playerName = player.getName();
        String name = playerName.toLowerCase(Locale.ROOT);
        if (PlayerUtils.isNpc(player) || validationService.isUnrestricted(name)) {
            return;
        }
        try {
            if (limboService.hasLimboPlayer(player)) {
                limboService.restoreData(player);
            } else {
                limboService.restorePendingOperator(player);
                if (settings.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)) {
                    quitLocations.add(PlayerAuth.builder()
                        .name(name)
                        .realName(playerName)
                        .location(spawnLoader.getPlayerLocationOrSpawn(player)).build());
                }
            }
        } finally {
            playerCache.removePlayer(name);
        }
    }
}
