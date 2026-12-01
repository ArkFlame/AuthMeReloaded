package fr.xephi.authme.initialization;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.output.ConsoleFilter;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.output.Log4JFilter;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import fr.xephi.authme.settings.properties.PluginSettings;
import org.apache.logging.log4j.LogManager;
import org.bstats.bukkit.Metrics;
import org.bstats.charts.SimplePie;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import static fr.xephi.authme.service.BukkitService.TICKS_PER_MINUTE;
import static fr.xephi.authme.settings.properties.EmailSettings.DELAY_RECALL;
import static fr.xephi.authme.settings.properties.EmailSettings.RECALL_PLAYERS;

/**
 * Contains actions such as migrations that should be performed on startup.
 */
public class OnStartupTasks {

    private static final AtomicBoolean CONSOLE_FILTER_SET = new AtomicBoolean();

    @Inject
    private DataSource dataSource;
    @Inject
    private Settings settings;
    @Inject
    private BukkitService bukkitService;
    @Inject
    private Messages messages;

    private final TaskTracker taskTracker = new TaskTracker();
    private CancellableTask recallEmailTask;

    /**
     * Sends bstats metrics.
     *
     * @param plugin the plugin instance
     * @param settings the settings
     */
    public static void sendMetrics(AuthMe plugin, Settings settings) {
        // We do not relocate as the library is downloaded at runtime
        System.setProperty("bstats.relocatecheck", "false");
        Metrics metrics = new Metrics(plugin, 164);

        metrics.addCustomChart(new SimplePie("messages_language",
            () -> settings.getProperty(PluginSettings.MESSAGES_LANGUAGE)));
        metrics.addCustomChart(new SimplePie("database_backend",
            () -> settings.getProperty(DatabaseSettings.BACKEND).toString()));
    }

    /**
     * Sets up the console filter if enabled. The reflective log4j check and filter installation
     * happen at most once per JVM.
     *
     * @param logger the plugin logger
     */
    public static void setupConsoleFilter(Logger logger) {
        if (!CONSOLE_FILTER_SET.compareAndSet(false, true)) {
            return;
        }
        // Try to set the log4j filter
        try {
            Class.forName("org.apache.logging.log4j.core.filter.AbstractFilter");
            org.apache.logging.log4j.core.Logger log4jLogger =
                (org.apache.logging.log4j.core.Logger) LogManager.getRootLogger();
            log4jLogger.addFilter(new Log4JFilter());
        } catch (ClassNotFoundException | NoClassDefFoundError e) {
            // log4j is not available
            ConsoleLoggerFactory.get(OnStartupTasks.class)
                .info("You're using Minecraft 1.6.x or older, Log4J support will be disabled");
            ConsoleFilter filter = new ConsoleFilter();
            logger.setFilter(filter);
            Bukkit.getLogger().setFilter(filter);
            Logger.getLogger("Minecraft").setFilter(filter);
        }
    }

    /**
     * Starts a task that regularly reminds players without a defined email to set their email,
     * if enabled. Repeated calls return the already started task instead of scheduling a second one.
     *
     * @return the task handle, or null if the task was not scheduled
     */
    public synchronized CancellableTask scheduleRecallEmailTask() {
        if (taskTracker.isClosed()) {
            return null;
        }
        if (recallEmailTask != null) {
            return recallEmailTask;
        }
        if (!settings.getProperty(RECALL_PLAYERS)) {
            return null;
        }
        recallEmailTask = bukkitService.runTaskTimerAsynchronously(this::sendRecallEmailReminders,
            1, (long) TICKS_PER_MINUTE * settings.getProperty(DELAY_RECALL));
        taskTracker.track(recallEmailTask);
        return recallEmailTask;
    }

    /** Cancels the tasks started by this instance. Safe to call repeatedly. */
    public void close() {
        taskTracker.close();
    }

    /** Reminds all logged players who still have no email address set. */
    private void sendRecallEmailReminders() {
        List<String> loggedPlayersWithEmptyMail = dataSource.getLoggedPlayersWithEmptyMail();
        bukkitService.runOnGlobalRegion(() -> {
            for (String playerWithoutMail : loggedPlayersWithEmptyMail) {
                Player player = bukkitService.getPlayerExact(playerWithoutMail);
                if (player != null) {
                    messages.send(player, MessageKey.ADD_EMAIL_MESSAGE);
                }
            }
        });
    }
}
