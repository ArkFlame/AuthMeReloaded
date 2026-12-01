package fr.xephi.authme;

import ch.jalu.injector.Injector;
import ch.jalu.injector.InjectorBuilder;
import com.google.common.annotations.VisibleForTesting;
import fr.xephi.authme.api.v3.AuthMeApi;
import fr.xephi.authme.command.CommandHandler;
import fr.xephi.authme.command.CommandInitializer;
import fr.xephi.authme.data.limbo.persistence.LimboPersistence;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.initialization.DataFolder;
import fr.xephi.authme.initialization.DataSourceProvider;
import fr.xephi.authme.initialization.OnShutdownPlayerSaver;
import fr.xephi.authme.initialization.OnStartupTasks;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.initialization.SettingsProvider;
import fr.xephi.authme.initialization.TaskCloser;
import fr.xephi.authme.listener.SpawnLocationTracker;
import fr.xephi.authme.listener.packetevents.PacketEventsService;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.platform.SchedulingAdapter;
import fr.xephi.authme.process.ProcessSharedActions;
import fr.xephi.authme.process.join.AsynchronousJoin;
import fr.xephi.authme.security.crypts.Sha256;
import fr.xephi.authme.service.BackupService;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.service.MigrationService;
import fr.xephi.authme.service.bungeecord.BungeeReceiver;
import fr.xephi.authme.service.yaml.YamlParseException;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SettingsWarner;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.task.CleanupTask;
import fr.xephi.authme.task.PeriodicTaskRegistry;
import fr.xephi.authme.task.purge.PurgeService;
import fr.xephi.authme.util.ExceptionUtils;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.java.JavaPluginLoader;
import org.bukkit.scheduler.BukkitScheduler;

import fr.xephi.authme.platform.BukkitCompatibilityAdapter;
import fr.xephi.authme.platform.ChatAdapter;
import fr.xephi.authme.platform.CommandRegistrationAdapter;
import fr.xephi.authme.platform.DialogAdapter;
import fr.xephi.authme.platform.EventRegistrationAdapter;
import fr.xephi.authme.platform.PacketInterceptionAdapter;
import fr.xephi.authme.platform.PlatformAdapter;
import fr.xephi.authme.platform.ReflectionFailureLogger;
import fr.xephi.authme.platform.TeleportAdapter;

import java.io.File;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

import static fr.xephi.authme.service.BukkitService.TICKS_PER_MINUTE;

/**
 * The AuthMe main class.
 */
public class AuthMe extends JavaPlugin {

    // Constants
    private static final String PLUGIN_NAME = "AuthMeRemastered";
    private static final String PLUGIN_AUTHOR = "ArkFlame Studios";
    private static final String LOG_FILENAME = "authme.log";
    private static final int CLEANUP_INTERVAL = 5 * TICKS_PER_MINUTE;
    private static final int MAX_SKIPPED_ADAPTERS = 16;
    private static final long SHUTDOWN_DRAIN_WAIT_MILLIS = 2_000L;

    // Version and build number values
    private static String pluginVersion = "N/D";
    private static String pluginBuildNumber = "Unknown";

    // Private instances
    private CommandHandler commandHandler;
    private Settings settings;
    private DataSource database;
    private BukkitService bukkitService;
    private Injector injector;
    private BackupService backupService;
    private ConsoleLogger logger;
    private OnShutdownPlayerSaver shutdownPlayerSaver;
    private CancellableTask cleanupTaskHandle;
    private CancellableTask recallEmailTaskHandle;
    private PeriodicTaskRegistry taskRegistry;
    private final Set<Class<? extends Listener>> registeredListeners = new HashSet<>();
    private final AtomicBoolean disabling = new AtomicBoolean();
    private final AtomicBoolean reloading = new AtomicBoolean();

    private final long shutdownDrainWaitMillis = SHUTDOWN_DRAIN_WAIT_MILLIS;

    /**
     * Required by Bukkit: the plugin class loader instantiates the main class through a public no-args constructor.
     */
    public AuthMe() {
    }

    /*
     * Constructor for unit testing.
     */
    @VisibleForTesting
    AuthMe(JavaPluginLoader loader, PluginDescriptionFile description, File dataFolder, File file) {
        super(loader, description, dataFolder, file);
    }

    /**
     * Get the plugin's name.
     *
     * @return The plugin's name.
     */
    public static String getPluginName() {
        return PLUGIN_NAME;
    }

    /**
     * Gets the display author of this distribution.
     *
     * @return the author shown in messages and logs
     */
    public static String getPluginAuthor() {
        return PLUGIN_AUTHOR;
    }

    /**
     * Get the plugin's version.
     *
     * @return The plugin's version.
     */
    public static String getPluginVersion() {
        return pluginVersion;
    }

    /**
     * Get the plugin's build number.
     *
     * @return The plugin's build number.
     */
    public static String getPluginBuildNumber() {
        return pluginBuildNumber;
    }

    /**
     * Method called when the server enables the plugin.
     */
    @Override
    public void onEnable() {
        // A second enable must never start services, register listeners or schedule tasks twice.
        if (injector != null) {
            return;
        }
        clearReloadState();
        disabling.set(false);
        reloading.set(false);

        readPluginVersion();
        ConsoleLogger.initialize(getLogger(), new File(getDataFolder(), LOG_FILENAME));
        logger = ConsoleLoggerFactory.get(AuthMe.class);

        PlatformSelection platformSelection;
        try {
            platformSelection = loadPlatformAdapter();
        } catch (Throwable th) {
            logStartupFailure("Aborting initialization of AuthMe:", th);
            stopOrUnload();
            return;
        }
        if (!isStartupAllowed(platformSelection)) {
            return;
        }
        if (initializeWithErrorHandling(platformSelection.adapter)) {
            finishStartup();
        }
    }

    /** Drops static state from a previous enable so it cannot suppress spawn fallback or the next login. */
    @VisibleForTesting
    static void clearReloadState() {
        SpawnLocationTracker.reset();
        ProcessSharedActions.clearQuitting();
    }

    /** Reads the version and build number from the plugin description. */
    private void readPluginVersion() {
        String versionRaw = getDescription().getVersion();
        int versionSeparator = versionRaw.lastIndexOf("-");
        if (versionSeparator != -1) {
            pluginVersion = versionRaw.substring(0, versionSeparator);
            pluginBuildNumber = versionRaw.substring(versionSeparator + 1).replaceFirst("^b", "");
        }
    }

    /** Runs the post-initialization phase: warnings, periodic tasks, backup, metrics and purge. */
    private void finishStartup() {
        injector.getSingleton(SettingsWarner.class).logWarningsForMisconfigurations();

        // The registry is owned by AuthMe: one keyed handle for the cleanup schedule, closed on disable.
        // A repeated finishStartup() cannot start a second cleanup task.
        taskRegistry = new PeriodicTaskRegistry(bukkitService);
        CleanupTask cleanupTask = injector.getSingleton(CleanupTask.class);
        cleanupTaskHandle = taskRegistry.registerAsync("cleanup", cleanupTask, CLEANUP_INTERVAL,
            () -> CLEANUP_INTERVAL);

        backupService.doBackup(BackupService.BackupCause.START);
        OnStartupTasks.sendMetrics(this, settings);

        logger.info(getPluginName() + " by " + getPluginAuthor() + " " + getPluginVersion()
            + " build n." + getPluginBuildNumber() + " successfully enabled!");

        injector.getSingleton(PurgeService.class).runAutoPurge();
    }

    /**
     * Checks whether the running environment allows the plugin to start, stopping it otherwise.
     *
     * @param platformSelection the platform adapter selected at startup
     * @return true if startup may continue, false if the plugin was stopped
     */
    private boolean isStartupAllowed(PlatformSelection platformSelection) {
        String warning;
        String compatibilityError = platformSelection.compatibilityError;
        if (compatibilityError != null) {
            warning = "You are running an unsupported server version (" + getServerNameVersionSafe() + "). "
                + compatibilityError;
        } else if (getServer().getPluginManager().isPluginEnabled("AuthMeBridge")) {
            // Prevent running AuthMeBridge due to major exploit issues
            warning = "Detected AuthMeBridge, support for it has been dropped as it was "
                + "causing exploit issues, please use AuthMeBungee instead! Aborting!";
        } else {
            return true;
        }
        logger.warning(warning);
        stopOrUnload();
        return false;
    }

    private boolean initializeWithErrorHandling(PlatformAdapter platformAdapter) {
        try {
            initialize(platformAdapter);
        } catch (Throwable th) {
            logStartupFailure("Aborting initialization of AuthMe:", th);
            stopOrUnload();
            return false;
        }
        return true;
    }

    /** Reports a startup failure with its root cause (or YAML parse detail) without losing the original error. */
    private void logStartupFailure(String message, Throwable th) {
        YamlParseException yamlParseException = ExceptionUtils.findThrowableInCause(YamlParseException.class, th);
        if (yamlParseException == null) {
            logger.logException(message, th);
            Throwable root = th;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            if (root != th) {
                logger.warning("Root cause: " + ExceptionUtils.formatException(root) + System.lineSeparator()
                    + com.google.common.base.Throwables.getStackTraceAsString(root));
            }
        } else {
            logger.logException("File '" + yamlParseException.getFile()
                + "' contains invalid YAML. Please run its contents through http://yamllint.com", yamlParseException);
        }
    }

    /**
     * Initialize the plugin and all the services.
     */
    private void initialize(PlatformAdapter platformAdapter) {
        // Create plugin folder
        getDataFolder().mkdir();

        // Create injector, provide elements from the Bukkit environment and register providers
        injector = createInjector(platformAdapter);

        // Get settings and set up logger
        settings = injector.getSingleton(Settings.class);
        ConsoleLoggerFactory.reloadSettings(settings);
        OnStartupTasks.setupConsoleFilter(getLogger());

        // Set all service fields on the AuthMe class
        instantiateServices(injector);

        CommandInitializer commandInitializer = injector.getSingleton(CommandInitializer.class);
        platformAdapter.registerCommands(this, commandHandler, commandInitializer.getCommands());
        registerTabCompleters();

        // Convert deprecated PLAINTEXT hash entries
        MigrationService.changePlainTextToSha256(settings, database, new Sha256());

        // If the server is empty (fresh start) just set all the players as unlogged
        if (bukkitService.getOnlinePlayers().isEmpty()) {
            database.purgeLogged();
        }

        // Register event listeners
        registerEventListeners(injector);

        // Start Email recall task if needed. Register it as a singleton so a config reload cancels and
        // reschedules it through SettingsDependent instead of leaving the old period in place.
        recallEmailTaskHandle = injector.getSingleton(OnStartupTasks.class).scheduleRecallEmailTask();
    }

    /**
     * Wires tab completion for the commands declared in plugin.yml. Platforms with a native command tree
     * (Paper Brigadier) use the same {@link CommandHandler} suggestion source, so no logic is duplicated.
     */
    private void registerTabCompleters() {
        for (String name : getDescription().getCommands().keySet()) {
            PluginCommand command = getCommand(name);
            if (command != null) {
                command.setTabCompleter((sender, cmd, alias, args) ->
                    commandHandler.getTabCompletions(sender, cmd.getName(), args));
            }
        }
    }

    /**
     * Creates the injector and registers the Bukkit environment, the providers and the platform adapters.
     *
     * @param platformAdapter the platform adapter in use
     * @return the configured injector
     */
    private Injector createInjector(PlatformAdapter platformAdapter) {
        Injector injector = new InjectorBuilder()
            .addDefaultHandlers("fr.xephi.authme")
            .create();
        Server server = getServer();
        injector.register(AuthMe.class, this);
        injector.register(Server.class, server);
        injector.register(PluginManager.class, server.getPluginManager());
        injector.register(BukkitScheduler.class, server.getScheduler());
        injector.provide(DataFolder.class, getDataFolder());
        injector.registerProvider(Settings.class, SettingsProvider.class);
        injector.registerProvider(DataSource.class, DataSourceProvider.class);
        injector.register(PlatformAdapter.class, platformAdapter);
        injector.register(BukkitCompatibilityAdapter.class, platformAdapter);
        injector.register(TeleportAdapter.class, platformAdapter);
        injector.register(ChatAdapter.class, platformAdapter);
        injector.register(EventRegistrationAdapter.class, platformAdapter);
        injector.register(SchedulingAdapter.class, platformAdapter);
        injector.register(DialogAdapter.class, platformAdapter);
        injector.register(CommandRegistrationAdapter.class, platformAdapter);
        injector.register(PacketInterceptionAdapter.class, platformAdapter);
        return injector;
    }

    /**
     * Picks the first registered adapter that is compatible with the running server; if none is,
     * the first one is returned so its compatibility error is reported at startup.
     */
    private PlatformSelection loadPlatformAdapter() {
        PlatformAdapter first = null;
        String firstError = null;
        Iterator<PlatformAdapter> adapters =
            ServiceLoader.load(PlatformAdapter.class, getClass().getClassLoader()).iterator();
        int skipped = 0;
        while (skipped < MAX_SKIPPED_ADAPTERS) {
            PlatformAdapter adapter;
            try {
                if (!adapters.hasNext()) {
                    break;
                }
                adapter = adapters.next();
            } catch (ServiceConfigurationError | LinkageError e) {
                // e.g. an adapter compiled for a newer Java than this server runs (the provider class is
                // loaded inside hasNext() on newer JDKs): skip it and try the next registered adapter
                ++skipped;
                logRecoverableFailure("Skipping incompatible platform adapter:", e);
                continue;
            }
            String compatibilityError = adapter.getCompatibilityError();
            if (compatibilityError == null) {
                return new PlatformSelection(adapter, null);
            }
            if (first == null) {
                first = adapter;
                firstError = compatibilityError;
            }
        }
        if (first != null) {
            return new PlatformSelection(first, firstError);
        }
        throw new IllegalStateException(
            "No PlatformAdapter found. Ensure you are using a version-specific AuthMe jar.");
    }

    /**
     * The platform adapter chosen at startup together with the compatibility error determined while
     * selecting it, so the error is not computed a second time.
     */
    private static final class PlatformSelection {
        private final PlatformAdapter adapter;
        private final String compatibilityError;

        PlatformSelection(PlatformAdapter adapter, String compatibilityError) {
            this.adapter = adapter;
            this.compatibilityError = compatibilityError;
        }
    }

    /**
     * Instantiates all services.
     *
     * @param injector the injector
     */
    void instantiateServices(Injector injector) {
        database = injector.getSingleton(DataSource.class);
        bukkitService = injector.getSingleton(BukkitService.class);
        commandHandler = injector.getSingleton(CommandHandler.class);
        backupService = injector.getSingleton(BackupService.class);

        // Resolve the shutdown saver while all dependencies are live; no reflective lookup is needed on disable.
        shutdownPlayerSaver = injector.createIfHasDependencies(OnShutdownPlayerSaver.class);

        // Trigger instantiation (class not used elsewhere)
        injector.getSingleton(BungeeReceiver.class);

        // Trigger construction of API classes; they will keep track of the singleton
        injector.getSingleton(AuthMeApi.class);
    }

    /**
     * Registers all event listeners.
     *
     * @param injector the injector
     */
    void registerEventListeners(Injector injector) {
        PluginManager pluginManager = getServer().getPluginManager();
        EventRegistrationAdapter eventRegistration = injector.getSingleton(EventRegistrationAdapter.class);
        Set<Class<? extends Listener>> listeners = new LinkedHashSet<>(eventRegistration.getListeners());

        // A reload must not register the same listener class a second time; Bukkit unregisters all of
        // a plugin's listeners on disable, so nothing can be unregistered individually here.
        for (Class<? extends Listener> listenerClass : listeners) {
            if (registeredListeners.add(listenerClass)) {
                pluginManager.registerEvents(injector.getSingleton(listenerClass), this);
            }
        }
    }

    /**
     * Reloads the configuration and all in-place services without rebuilding the injector, closing the
     * data source or recreating recurring tasks. A concurrent reload is ignored so the config is read and
     * applied exactly once per reload cycle.
     */
    public void reloadPlugin() {
        if (disabling.get() || !reloading.compareAndSet(false, true)) {
            return;
        }
        try {
            Injector currentInjector = injector;
            Settings currentSettings = settings;
            if (currentInjector == null || currentSettings == null) {
                return;
            }

            currentSettings.reload();
            ConsoleLoggerFactory.reloadSettings(currentSettings);
            currentInjector.getSingleton(SettingsWarner.class).logWarningsForMisconfigurations();
            // Services are immutable references here: only stateful services and message files refresh.
            currentInjector.retrieveAllOfType(Reloadable.class).forEach(Reloadable::reload);
            currentInjector.retrieveAllOfType(SettingsDependent.class).forEach(s -> s.reload(currentSettings));
            registerEventListeners(currentInjector);
        } catch (RuntimeException e) {
            ConsoleLogger currentLogger = logger;
            if (currentLogger != null) {
                currentLogger.logException("Encountered exception during reload of AuthMe:", e);
            } else {
                getLogger().log(Level.SEVERE, "Encountered exception during reload of AuthMe:", e);
            }
            stopOrUnload();
        } finally {
            reloading.set(false);
            // A reload must re-arm log-once probes even when applying the new settings failed.
            ReflectionFailureLogger.reset();
        }
    }

    /**
     * Stops the server or disables the plugin, as defined in the configuration.
     */
    public void stopOrUnload() {
        // onDisable clears the settings field; read the flag before disabling the plugin.
        Settings currentSettings = settings;
        setEnabled(false);
        if (currentSettings == null || currentSettings.getProperty(SecuritySettings.STOP_SERVER_ON_PROBLEM)) {
            getLogger().warning("THE SERVER IS GOING TO SHUT DOWN AS DEFINED IN THE CONFIGURATION!");
            getServer().shutdown();
        }
    }

    @Override
    public void onDisable() {
        // Bukkit may call onDisable twice (abort plus shutdown); only the first call releases resources.
        if (!disabling.compareAndSet(false, true)) {
            return;
        }
        clearReloadState();

        // onDisable also runs on premature aborts, so every field may be null. Release references first so
        // no state survives the disable and a later enable always builds a fresh, complete set of services.
        CancellableTask cleanupHandle = cleanupTaskHandle;
        CancellableTask recallHandle = recallEmailTaskHandle;
        PeriodicTaskRegistry registry = taskRegistry;
        OnShutdownPlayerSaver saver = shutdownPlayerSaver;
        BackupService backup = backupService;
        DataSource dataSource = database;
        ConsoleLogger currentLogger = logger;
        Injector currentInjector = injector;
        // Only an instance created earlier has a writer thread, hook and queued writes to release.
        LimboPersistence limboPersistence = currentInjector == null ? null
            : currentInjector.getIfAvailable(LimboPersistence.class);
        // Global PacketEvents listeners retain PlayerCache/DataSource; capture the service before
        // the injector is nulled so cleanup can run even if an earlier disable step throws.
        PacketEventsService packetEventsService = currentInjector == null ? null
            : currentInjector.getIfAvailable(PacketEventsService.class);
        // Cancel join retries scheduled by a join task: a cancelled retry would otherwise leave the
        // player's name claimed in AsynchronousJoin for the rest of the JVM's lifetime.
        AsynchronousJoin joinProcess = currentInjector == null ? null
            : currentInjector.getIfAvailable(AsynchronousJoin.class);
        if (joinProcess != null) {
            joinProcess.clearJoining();
        }
        // Release schedules and the startup task tracker that are not reachable through the fields above.
        OnStartupTasks startupTasks = currentInjector == null ? null
            : currentInjector.getIfAvailable(OnStartupTasks.class);
        DataSourceProvider dataSourceProvider = currentInjector == null ? null
            : currentInjector.getIfAvailable(DataSourceProvider.class);
        injector = null;
        settings = null;
        database = null;
        bukkitService = null;
        commandHandler = null;
        backupService = null;
        logger = null;
        shutdownPlayerSaver = null;
        cleanupTaskHandle = null;
        recallEmailTaskHandle = null;
        taskRegistry = null;
        registeredListeners.clear();

        try {
            // Stop recurring work before saving and closing the data source. A completed startup owns
            // its repeating tasks through the registry; the direct handle is the fallback for an
            // aborted or test-constructed instance that never created one.
            if (registry != null) {
                registry.close();
            } else if (cleanupHandle != null) {
                cleanupHandle.cancel();
            }
            if (startupTasks != null) {
                startupTasks.close();
            }
            if (recallHandle != null) {
                recallHandle.cancel();
            }
            // Cancel the tracker task started while creating the data source before it is closed.
            if (dataSourceProvider != null) {
                dataSourceProvider.cancelPendingTasks();
            }
            try {
                try {
                    if (saver != null) {
                        saver.saveAllPlayers();
                    }
                    if (backup != null) {
                        backup.doBackup(BackupService.BackupCause.STOP);
                        // Wait for the dispatched backup before the data source is closed
                        backup.shutdown();
                    }
                } finally {
                    // Flush queued writes and remove the hook of the old class loader on reload.
                    if (limboPersistence != null) {
                        limboPersistence.shutdown();
                    }
                }
            } finally {
                // Wait for async tasks and close data source, even if saving or the backup failed
                drainTasksAndCloseDataSource(dataSource);
            }

            String disabledMessage = "AuthMe " + getDescription().getVersion() + " disabled!";
            if (currentLogger == null) {
                getLogger().info(disabledMessage);
            } else {
                currentLogger.info(disabledMessage);
            }
        } finally {
            AuthMeApi.clearInstance(this);
            // Unregister global packet listeners even when saving, backup or data source close failed.
            // The service's disable() is idempotent and a no-op if PacketEvents never initialized.
            if (packetEventsService != null) {
                try {
                    packetEventsService.disable();
                } catch (RuntimeException e) {
                    String message = "Could not unregister PacketEvents listeners on shutdown";
                    if (currentLogger != null) {
                        currentLogger.logException(message, e);
                    } else {
                        getLogger().log(Level.WARNING, message, e);
                    }
                }
            }
            // Keep the shared logger/writer open until the final log line above was emitted:
            // PluginDisableEvent runs first, and closing them earlier would discard that line.
            ConsoleLoggerFactory.clear();
            ConsoleLogger.clearReferences();
            ReflectionFailureLogger.reset();
        }
    }

    /**
     * Drains pending Bukkit workers on a daemon thread so a slow task cannot freeze server shutdown.
     * The data source is closed by {@link TaskCloser} in its finally block, even when interrupted.
     */
    private void drainTasksAndCloseDataSource(DataSource dataSource) {
        Thread drain = new Thread(() -> new TaskCloser(this, dataSource).run(), "authme-shutdown-drain");
        drain.setDaemon(true);
        drain.start();
        try {
            drain.join(shutdownDrainWaitMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (drain.isAlive()) {
            // TaskCloser's sleep loop exits on interrupt and still closes the data source in its finally block.
            drain.interrupt();
        }
    }

    /**
     * Handle Bukkit commands.
     *
     * @param sender       The command sender (Bukkit).
     * @param cmd          The command (Bukkit).
     * @param commandLabel The command label (Bukkit).
     * @param args         The command arguments (Bukkit).
     * @return True if the command was executed, false otherwise.
     */
    @Override
    public boolean onCommand(CommandSender sender, Command cmd,
                             String commandLabel, String[] args) {
        // Make sure the command handler has been initialized
        if (commandHandler == null) {
            getLogger().severe("AuthMe command handler is not available");
            return false;
        }

        // Handle the command
        return commandHandler.processCommand(sender, commandLabel, args);
    }

    /**
     * Logs a recoverable failure with context, using the plugin logger once one exists. The fallback
     * keeps startup and shutdown paths from failing just because logging is not initialized yet.
     */
    private void logRecoverableFailure(String message, Throwable th) {
        ConsoleLogger currentLogger = logger;
        if (currentLogger != null) {
            currentLogger.logException(message, th);
        } else {
            ConsoleLoggerFactory.get(AuthMe.class).logException(message, th);
        }
    }

    private String getServerNameVersionSafe() {
        try {
            return getServer().getName() + " v. " + getServer().getVersion();
        } catch (Throwable th) {
            logRecoverableFailure("Could not read server name and version:", th);
            return "-";
        }
    }
}
