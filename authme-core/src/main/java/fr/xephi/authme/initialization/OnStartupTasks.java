package fr.xephi.authme.initialization;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.ConsoleLogger;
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
import fr.xephi.authme.task.PeriodicTaskRegistry;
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
public class OnStartupTasks implements SettingsDependent {

    private static final AtomicBoolean CONSOLE_FILTER_SET = new AtomicBoolean();
    private static final String RECALL_TASK_KEY = "email-recall";

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(OnStartupTasks.class);

    @Inject
    private DataSource dataSource;
    @Inject
    private Settings settings;
    @Inject
    private BukkitService bukkitService;
    @Inject
    private Messages messages;

    private PeriodicTaskRegistry taskRegistry;
    /** Period in ticks of the currently registered recall task, or -1 when none is live. */
    private long recallPeriodTicks = -1;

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
        if (taskRegistry != null && taskRegistry.isClosed()) {
            return null;
        }
        if (!settings.getProperty(RECALL_PLAYERS)) {
            return null;
        }
        if (taskRegistry == null) {
            taskRegistry = new PeriodicTaskRegistry(bukkitService);
        }
        long period = (long) TICKS_PER_MINUTE * settings.getProperty(DELAY_RECALL);
        CancellableTask handle = taskRegistry.registerAsync(RECALL_TASK_KEY,
            this::sendRecallEmailReminders, 1, () -> period);
        if (handle != null) {
            recallPeriodTicks = period;
        }
        return handle;
    }

    /** Cancels the tasks started by this instance. Safe to call repeatedly. */
    public void close() {
        if (taskRegistry != null) {
            taskRegistry.close();
        }
    }

    /**
     * Applies reloaded settings: cancels the email recall task when disabled, schedules it when it was
     * not running, and reschedules it when the configured delay changed. A changed period cannot be
     * applied to a live task, so the old schedule must be cancelled before re-registering it.
     *
     * @param settings the reloaded settings instance
     */
    @Override
    public synchronized void reload(Settings settings) {
        this.settings = settings;
        boolean enabled = settings.getProperty(RECALL_PLAYERS);
        long period = (long) TICKS_PER_MINUTE * settings.getProperty(DELAY_RECALL);
        if (taskRegistry == null || taskRegistry.isClosed()) {
            if (enabled) {
                scheduleRecallEmailTask();
            }
            return;
        }
        if (!enabled) {
            taskRegistry.cancel(RECALL_TASK_KEY);
            recallPeriodTicks = -1;
            return;
        }
        if (recallPeriodTicks != period) {
            taskRegistry.cancel(RECALL_TASK_KEY);
            recallPeriodTicks = -1;
            scheduleRecallEmailTask();
        }
    }

    /** Reminds all logged players who still have no email address set. */
    private void sendRecallEmailReminders() {
        List<String> loggedPlayersWithEmptyMail;
        try {
            loggedPlayersWithEmptyMail = dataSource.getLoggedPlayersWithEmptyMail();
        } catch (RuntimeException e) {
            logger.logException("Could not retrieve players without an email for the recall task:", e);
            return;
        }
        try {
            bukkitService.runOnGlobalRegion(() -> {
                for (String playerWithoutMail : loggedPlayersWithEmptyMail) {
                    try {
                        Player player = bukkitService.getPlayerExact(playerWithoutMail);
                        if (player != null) {
                            messages.send(player, MessageKey.ADD_EMAIL_MESSAGE);
                        }
                    } catch (RuntimeException e) {
                        logger.logException("Could not send the email recall reminder to '"
                            + playerWithoutMail + "':", e);
                    }
                }
            });
        } catch (RuntimeException e) {
            logger.logException("Could not schedule email recall reminders on the global region:", e);
        }
    }
}
