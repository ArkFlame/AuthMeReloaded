package fr.xephi.authme;

import ch.jalu.injector.Injector;
import fr.xephi.authme.command.CommandHandler;
import fr.xephi.authme.data.limbo.persistence.LimboPersistence;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.initialization.DataSourceProvider;
import fr.xephi.authme.initialization.OnShutdownPlayerSaver;
import fr.xephi.authme.initialization.OnStartupTasks;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.listener.BlockListener;
import fr.xephi.authme.listener.EntityListener;
import fr.xephi.authme.listener.PlayerListener;
import fr.xephi.authme.listener.SpawnLocationTracker;
import fr.xephi.authme.listener.packetevents.PacketEventsService;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.platform.EventRegistrationAdapter;
import fr.xephi.authme.platform.ReflectionFailureLogger;
import fr.xephi.authme.process.ProcessSharedActions;
import fr.xephi.authme.service.BackupService;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SettingsWarner;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.task.PeriodicTaskRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPluginLoader;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitWorker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Lifecycle tests for plugin reload and shutdown: no live server, no sleeps.
 */
@ExtendWith(MockitoExtension.class)
class AuthMeReloadTest {

    @Mock
    private Server server;

    @Mock
    private PluginManager pluginManager;

    @Mock
    private BukkitScheduler scheduler;

    private AuthMe authMe;
    private Object previousServer;

    @TempDir
    static File dataFolder;

    @BeforeEach
    void initAuthMe() {
        lenient().when(server.getLogger()).thenReturn(Logger.getAnonymousLogger());
        JavaPluginLoader pluginLoader = new JavaPluginLoader(server);
        previousServer = ReflectionTestUtils.getFieldValue(Bukkit.class, null, "server");
        ReflectionTestUtils.setField(Bukkit.class, null, "server", server);
        PluginDescriptionFile descriptionFile = new PluginDescriptionFile(
            "AuthMe", "N/A", AuthMe.class.getCanonicalName());
        authMe = new AuthMe(pluginLoader, descriptionFile, dataFolder, null);
        TestHelper.setupLogger();
    }

    @AfterEach
    void clearLoggerSettings() {
        // Reload changes the static settings used by ConsoleLogger; do not leak a mock into other tests.
        ReflectionTestUtils.setField(ConsoleLoggerFactory.class, null, "settings", null);
        ReflectionTestUtils.setField(Bukkit.class, null, "server", previousServer);
        AuthMe.clearReloadState();
    }

    @Test
    void shouldReleaseResourcesOnlyOnceOnDoubleDisable() throws InterruptedException {
        given(server.getScheduler()).willReturn(scheduler);
        DataSource dataSource = mock(DataSource.class);
        BackupService backup = mock(BackupService.class);
        OnShutdownPlayerSaver saver = mock(OnShutdownPlayerSaver.class);
        LimboPersistence limbo = mock(LimboPersistence.class);
        Injector injector = mock(Injector.class);
        given(injector.getIfAvailable(LimboPersistence.class)).willReturn(limbo);
        CountDownLatch dataSourceClosed = new CountDownLatch(1);
        doAnswer(invocation -> {
            dataSourceClosed.countDown();
            return null;
        }).when(dataSource).closeConnection();
        CancellableTask cleanupHandle = mock(CancellableTask.class);
        CancellableTask recallHandle = mock(CancellableTask.class);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "injector", injector);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "database", dataSource);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "backupService", backup);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "shutdownPlayerSaver", saver);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "cleanupTaskHandle", cleanupHandle);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "recallEmailTaskHandle", recallHandle);

        authMe.onDisable();
        authMe.onDisable();
        assertTrue(dataSourceClosed.await(2, TimeUnit.SECONDS));

        verify(cleanupHandle, times(1)).cancel();
        verify(recallHandle, times(1)).cancel();
        verify(saver, times(1)).saveAllPlayers();
        verify(backup, times(1)).doBackup(BackupService.BackupCause.STOP);
        verify(backup, times(1)).shutdown();
        verify(limbo, times(1)).shutdown();
        verify(dataSource, times(1)).closeConnection();
        verify(scheduler, times(1)).getActiveWorkers();
        InOrder order = inOrder(limbo, dataSource);
        order.verify(limbo).shutdown();
        order.verify(dataSource).closeConnection();
    }

    @Test
    void shouldUnregisterPacketListenersAndClearFactoryEvenWhenShutdownStepFails() {
        given(server.getScheduler()).willReturn(scheduler);
        DataSource dataSource = mock(DataSource.class);
        OnShutdownPlayerSaver saver = mock(OnShutdownPlayerSaver.class);
        doThrow(new IllegalStateException("save failed")).when(saver).saveAllPlayers();
        Injector injector = mock(Injector.class);
        PacketEventsService packetService = mock(PacketEventsService.class);
        given(injector.getIfAvailable(LimboPersistence.class)).willReturn(null);
        given(injector.getIfAvailable(PacketEventsService.class)).willReturn(packetService);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "injector", injector);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "database", dataSource);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "shutdownPlayerSaver", saver);
        ConsoleLoggerFactory.get(String.class);
        assertTrue(ConsoleLoggerFactory.getTotalLoggers() > 0);

        assertThrows(IllegalStateException.class, authMe::onDisable);
        authMe.onDisable(); // second call is a no-op and must not unregister twice

        verify(packetService, times(1)).disable();
        verify(dataSource, times(1)).closeConnection();
        assertEquals(0, ConsoleLoggerFactory.getTotalLoggers());
    }

    @Test
    void shouldCancelKeyedTasksThroughRegistryOnDisable() {
        given(server.getScheduler()).willReturn(scheduler);
        BukkitService bukkitService = mock(BukkitService.class);
        CancellableTask handle = mock(CancellableTask.class);
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong()))
            .willReturn(handle);
        PeriodicTaskRegistry registry = new PeriodicTaskRegistry(bukkitService);
        registry.registerAsync("cleanup", () -> { }, 10L, () -> 10L);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "taskRegistry", registry);

        authMe.onDisable();
        authMe.onDisable();

        verify(handle, times(1)).cancel();
    }

    @Test
    void shouldCancelDataSourceTasksAndStartupTasksOnDisable() {
        given(server.getScheduler()).willReturn(scheduler);
        DataSourceProvider provider = mock(DataSourceProvider.class);
        OnStartupTasks startupTasks = mock(OnStartupTasks.class);
        Injector injector = mock(Injector.class);
        lenient().when(injector.getIfAvailable(DataSourceProvider.class)).thenReturn(provider);
        lenient().when(injector.getIfAvailable(OnStartupTasks.class)).thenReturn(startupTasks);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "injector", injector);
        DataSource dataSource = mock(DataSource.class);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "database", dataSource);

        authMe.onDisable();

        // The tracked startup task is cancelled before the data source is drained and closed.
        InOrder order = inOrder(provider, dataSource);
        order.verify(provider).cancelPendingTasks();
        order.verify(dataSource).closeConnection();
        verify(startupTasks).close();
    }

    @Test
    void shouldBoundWaitForSlowAsyncWorkersOnDisable() throws InterruptedException {
        given(server.getScheduler()).willReturn(scheduler);
        BukkitWorker worker = mock(BukkitWorker.class);
        given(worker.getOwner()).willReturn(authMe);
        given(worker.getTaskId()).willReturn(7);
        given(scheduler.getActiveWorkers()).willReturn(Collections.singletonList(worker));
        DataSource dataSource = mock(DataSource.class);
        CountDownLatch dataSourceClosed = new CountDownLatch(1);
        doAnswer(invocation -> {
            dataSourceClosed.countDown();
            return null;
        }).when(dataSource).closeConnection();
        ReflectionTestUtils.setField(AuthMe.class, authMe, "database", dataSource);

        // onDisable joins the daemon drain thread for at most SHUTDOWN_DRAIN_WAIT_MILLIS, then completes.
        assertTimeoutPreemptively(Duration.ofSeconds(4), authMe::onDisable);

        assertTrue(dataSourceClosed.await(2, TimeUnit.SECONDS));
        verify(dataSource, times(1)).closeConnection();
    }

    @Test
    void shouldClearStaticStateUsedByEnableAndDisable() throws InterruptedException {
        given(server.getScheduler()).willReturn(scheduler);

        SpawnLocationTracker.markEventCalled();
        ProcessSharedActions.beginQuit("Bobby");
        assertTrue(SpawnLocationTracker.isEventCalled());
        assertTrue(ProcessSharedActions.isQuitting("Bobby"));

        AuthMe.clearReloadState();
        assertFalse(SpawnLocationTracker.isEventCalled());
        assertFalse(ProcessSharedActions.isQuitting("Bobby"));

        SpawnLocationTracker.markEventCalled();
        ProcessSharedActions.beginQuit("Bobby");
        authMe.onDisable();
        assertFalse(SpawnLocationTracker.isEventCalled());
        assertFalse(ProcessSharedActions.isQuitting("Bobby"));
    }

    @Test
    void shouldLogAndFallBackWhenServerVersionIsUnavailable() throws Exception {
        Logger logger = TestHelper.setupLogger();
        ReflectionTestUtils.setField(AuthMe.class, authMe, "logger", ConsoleLoggerFactory.get(AuthMe.class));
        given(server.getName()).willThrow(new IllegalStateException("server gone"));

        String version = ReflectionTestUtils.invokeMethod(
            ReflectionTestUtils.getMethod(AuthMe.class, "getServerNameVersionSafe"), authMe);

        assertEquals("-", version);
        verify(logger).warning(startsWith("Could not read server name and version:"));
    }

    @Test
    void shouldIgnoreOverlappingReloads() throws Exception {
        Injector injector = mock(Injector.class);
        Settings settings = mock(Settings.class);
        prepareReload(injector, settings);

        CountDownLatch reloadEntered = new CountDownLatch(1);
        CountDownLatch releaseReload = new CountDownLatch(1);
        Reloadable blocking = mock(Reloadable.class);
        doAnswer(invocation -> {
            reloadEntered.countDown();
            releaseReload.await(5, TimeUnit.SECONDS);
            return null;
        }).when(blocking).reload();
        Reloadable other = mock(Reloadable.class);
        SettingsDependent dependent = mock(SettingsDependent.class);
        given(injector.retrieveAllOfType(Reloadable.class)).willReturn(List.of(blocking, other));
        given(injector.retrieveAllOfType(SettingsDependent.class)).willReturn(List.of(dependent));

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> first = executor.submit(authMe::reloadPlugin);
            assertTrue(reloadEntered.await(5, TimeUnit.SECONDS));

            // The second call must return immediately without reloading the config or the services.
            authMe.reloadPlugin();
            verify(settings, times(1)).reload();
            verify(other, times(0)).reload();

            releaseReload.countDown();
            first.get(5, TimeUnit.SECONDS);
            verify(blocking, times(1)).reload();
            verify(other, times(1)).reload();
            verify(dependent, times(1)).reload(settings);

            // A reload after the first one finished is allowed again.
            authMe.reloadPlugin();
            verify(settings, times(2)).reload();
        } finally {
            releaseReload.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void shouldRegisterOnlyNewListenersAcrossRepeatedCalls() {
        Injector injector = mock(Injector.class);
        EventRegistrationAdapter adapter = mock(EventRegistrationAdapter.class);
        PlayerListener playerListener = mock(PlayerListener.class);
        BlockListener blockListener = mock(BlockListener.class);
        EntityListener entityListener = mock(EntityListener.class);
        given(server.getPluginManager()).willReturn(pluginManager);
        given(injector.getSingleton(EventRegistrationAdapter.class)).willReturn(adapter);
        given(adapter.getListeners()).willReturn(
            List.of(PlayerListener.class, BlockListener.class, PlayerListener.class));
        given(injector.getSingleton(PlayerListener.class)).willReturn(playerListener);
        given(injector.getSingleton(BlockListener.class)).willReturn(blockListener);
        given(injector.getSingleton(EntityListener.class)).willReturn(entityListener);

        authMe.registerEventListeners(injector);
        authMe.registerEventListeners(injector);
        verify(pluginManager, times(1)).registerEvents(playerListener, authMe);
        verify(pluginManager, times(1)).registerEvents(blockListener, authMe);

        // Only the newly added listener is registered; existing ones are left alone.
        given(adapter.getListeners()).willReturn(List.of(PlayerListener.class, EntityListener.class));
        authMe.registerEventListeners(injector);
        verify(pluginManager, times(1)).registerEvents(entityListener, authMe);
        verify(pluginManager, times(1)).registerEvents(playerListener, authMe);
        verify(pluginManager, times(1)).registerEvents(blockListener, authMe);
    }

    @Test
    void shouldKeepCommandsAvailableAfterReload() {
        Injector injector = mock(Injector.class);
        Settings settings = mock(Settings.class);
        prepareReload(injector, settings);
        CommandHandler commandHandler = mock(CommandHandler.class);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "commandHandler", commandHandler);
        CommandSender sender = mock(CommandSender.class);
        Command command = mock(Command.class);
        String[] args = {"reload"};
        given(commandHandler.processCommand(sender, "authme", args)).willReturn(true);

        authMe.reloadPlugin();

        assertTrue(authMe.onCommand(sender, command, "authme", args));
        verify(commandHandler, times(1)).processCommand(sender, "authme", args);
    }

    @Test
    void shouldReArmReflectionWarningsOnReload() {
        Injector injector = mock(Injector.class);
        Settings settings = mock(Settings.class);
        prepareReload(injector, settings);

        List<LogRecord> records = captureReflectionLog(() -> {
            ReflectionFailureLogger.logOnce("ReloadProbe", null);
            ReflectionFailureLogger.logOnce("ReloadProbe", null);
            authMe.reloadPlugin();
            ReflectionFailureLogger.logOnce("ReloadProbe", null);
        });

        assertEquals(2, records.size());
        assertTrue(records.get(0).getMessage().contains("ReloadProbe"));
        assertTrue(records.get(1).getMessage().contains("ReloadProbe"));
    }

    @Test
    void shouldReArmReflectionWarningsOnDisable() {
        given(server.getScheduler()).willReturn(scheduler);

        List<LogRecord> records = captureReflectionLog(() -> {
            ReflectionFailureLogger.logOnce("DisableProbe", null);
            ReflectionFailureLogger.logOnce("DisableProbe", null);
            authMe.onDisable();
            ReflectionFailureLogger.logOnce("DisableProbe", null);
        });

        assertEquals(2, records.size());
    }

    private List<LogRecord> captureReflectionLog(Runnable action) {
        Logger logger = Logger.getLogger(ReflectionFailureLogger.class.getName());
        Level previousLevel = logger.getLevel();
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
                // No buffered records.
            }

            @Override
            public void close() {
                records.clear();
            }
        };
        ReflectionFailureLogger.reset();
        logger.setLevel(Level.FINE);
        logger.addHandler(handler);
        try {
            action.run();
        } finally {
            logger.removeHandler(handler);
            logger.setLevel(previousLevel);
            ReflectionFailureLogger.reset();
        }
        return records;
    }

    private void prepareReload(Injector injector, Settings settings) {
        given(settings.getProperty(SecuritySettings.USE_LOGGING)).willReturn(false);
        EventRegistrationAdapter adapter = mock(EventRegistrationAdapter.class);
        given(server.getPluginManager()).willReturn(pluginManager);
        given(injector.getSingleton(SettingsWarner.class)).willReturn(mock(SettingsWarner.class));
        given(injector.getSingleton(EventRegistrationAdapter.class)).willReturn(adapter);
        given(adapter.getListeners()).willReturn(Collections.emptyList());
        ReflectionTestUtils.setField(AuthMe.class, authMe, "injector", injector);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "settings", settings);
    }
}
