package fr.xephi.authme;

import ch.jalu.configme.resource.PropertyReader;
import ch.jalu.configme.resource.PropertyResource;
import ch.jalu.injector.Injector;
import ch.jalu.injector.InjectorBuilder;
import com.google.common.io.Files;
import fr.xephi.authme.api.v3.AuthMeApi;
import fr.xephi.authme.command.CommandHandler;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.initialization.DataFolder;
import fr.xephi.authme.initialization.OnShutdownPlayerSaver;
import fr.xephi.authme.listener.BlockListener;
import fr.xephi.authme.listener.LegacyPlayerLoginListener;
import fr.xephi.authme.listener.LegacyPlayerSpawnLocationListener;
import fr.xephi.authme.listener.PlayerListener;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.platform.BukkitCompatibilityAdapter;
import fr.xephi.authme.platform.ChatAdapter;
import fr.xephi.authme.platform.CommandRegistrationAdapter;
import fr.xephi.authme.platform.DialogAdapter;
import fr.xephi.authme.platform.EventRegistrationAdapter;
import fr.xephi.authme.platform.PacketInterceptionAdapter;
import fr.xephi.authme.platform.PlatformAdapter;
import fr.xephi.authme.platform.SchedulingAdapter;
import fr.xephi.authme.platform.TeleportAdapter;
import fr.xephi.authme.process.Management;
import fr.xephi.authme.process.login.ProcessSyncPlayerLogin;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.service.BackupService;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.service.bungeecord.BungeeReceiver;
import fr.xephi.authme.service.bungeecord.BungeeSender;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.task.purge.PurgeService;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPluginLoader;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static fr.xephi.authme.settings.properties.AuthMeSettingsRetriever.buildConfigurationData;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.withSettings;

/**
 * Integration test verifying that all services can be initialized in {@link AuthMe}
 * with the {@link Injector}.
 */
@ExtendWith(MockitoExtension.class)
class AuthMeInitializationTest {

    @Mock
    private Server server;

    @Mock
    private PluginManager pluginManager;

    private AuthMe authMe;

    private Object previousServer;

    @TempDir
    File dataFolder;

    @BeforeEach
    void initAuthMe() throws IOException {
        Files.copy(TestHelper.getJarFile(TestHelper.PROJECT_ROOT + "config.test.yml"),
            new File(dataFolder, "config.yml"));
        lenient().when(server.getLogger()).thenReturn(Logger.getAnonymousLogger());
        JavaPluginLoader pluginLoader = new JavaPluginLoader(server);
        previousServer = ReflectionTestUtils.getFieldValue(Bukkit.class, null, "server");
        ReflectionTestUtils.setField(Bukkit.class, null, "server", server);

        // PluginDescriptionFile is final: need to create a sample one
        PluginDescriptionFile descriptionFile = new PluginDescriptionFile(
            "AuthMe", "N/A", AuthMe.class.getCanonicalName());

        authMe = new AuthMe(pluginLoader, descriptionFile, dataFolder, null);
    }

    @AfterEach
    void resetStaticState() {
        ReflectionTestUtils.setField(Bukkit.class, null, "server", previousServer);
        ReflectionTestUtils.setField(ConsoleLogger.class, null, "logger", null);
        ReflectionTestUtils.setField(AuthMeApi.class, null, "singleton", null);
    }

    @Test
    void shouldInitializeAllServices() {
        // given
        PropertyResource resource = mock(PropertyResource.class);
        given(resource.createReader()).willReturn(mock(PropertyReader.class));
        Settings settings = new Settings(dataFolder, resource, null, buildConfigurationData());

        given(server.getPluginManager()).willReturn(pluginManager);
        TestHelper.setupLogger();

        Injector injector = new InjectorBuilder().addDefaultHandlers("fr.xephi.authme").create();
        injector.provide(DataFolder.class, dataFolder);
        injector.register(Server.class, server);
        injector.register(PluginManager.class, pluginManager);

        injector.register(AuthMe.class, authMe);
        injector.register(Settings.class, settings);
        injector.register(DataSource.class, mock(DataSource.class));
        injector.register(PlayerCache.class, mock(PlayerCache.class));
        injector.register(BukkitService.class, mock(BukkitService.class));
        // PlayerCache has a package-private constructor, so the injector cannot instantiate it here.
        injector.register(PlayerCache.class, mock(PlayerCache.class));
        PlatformAdapter platformAdapter = mock(PlatformAdapter.class);
        given(platformAdapter.getListeners()).willReturn(EventRegistrationAdapter.getCommonListeners());
        injector.register(PlatformAdapter.class, platformAdapter);
        injector.register(BukkitCompatibilityAdapter.class, platformAdapter);
        injector.register(TeleportAdapter.class, platformAdapter);
        injector.register(ChatAdapter.class, platformAdapter);
        injector.register(EventRegistrationAdapter.class, platformAdapter);
        injector.register(SchedulingAdapter.class, platformAdapter);
        injector.register(DialogAdapter.class, platformAdapter);
        injector.register(CommandRegistrationAdapter.class, platformAdapter);
        injector.register(PacketInterceptionAdapter.class, platformAdapter);

        // when
        authMe.instantiateServices(injector);
        authMe.registerEventListeners(injector);

        // then
        // Take a few samples and ensure that they are not null
        List<Class<?>> services = List.of(AuthMeApi.class, BlockListener.class, BungeeReceiver.class,
            BungeeSender.class, CommandHandler.class, Management.class, PasswordSecurity.class,
            PermissionsManager.class, ProcessSyncPlayerLogin.class, PurgeService.class);
        for (Class<?> service : services) {
            assertThat(service.getSimpleName(), injector.getIfAvailable(service), not(nullValue()));
        }
    }

    @Test
    void shouldRegisterPlatformListenersFromAdapter() {
        // given
        Injector injector = mock(Injector.class);
        PlatformAdapter platformAdapter = mock(PlatformAdapter.class);
        PlayerListener playerListener = mock(PlayerListener.class);
        LegacyPlayerLoginListener legacyLoginListener = new LegacyPlayerLoginListener();
        LegacyPlayerSpawnLocationListener legacySpawnListener = new LegacyPlayerSpawnLocationListener();
        List<Class<? extends Listener>> listeners = List.of(PlayerListener.class,
            LegacyPlayerLoginListener.class, LegacyPlayerSpawnLocationListener.class);
        given(server.getPluginManager()).willReturn(pluginManager);
        given(injector.getSingleton(EventRegistrationAdapter.class)).willReturn(platformAdapter);
        given(platformAdapter.getListeners()).willReturn(listeners);
        given(injector.getSingleton(PlayerListener.class)).willReturn(playerListener);
        given(injector.getSingleton(LegacyPlayerLoginListener.class)).willReturn(legacyLoginListener);
        given(injector.getSingleton(LegacyPlayerSpawnLocationListener.class)).willReturn(legacySpawnListener);

        // when
        authMe.registerEventListeners(injector);

        // then
        verify(pluginManager).registerEvents(playerListener, authMe);
        verify(pluginManager).registerEvents(legacyLoginListener, authMe);
        verify(pluginManager).registerEvents(legacySpawnListener, authMe);
    }

    @Test
    void shouldRegisterBukkitCompatibilityAdapterViaInitialize() throws Exception {
        // given
        given(server.getPluginManager()).willReturn(pluginManager);
        given(server.getScheduler()).willReturn(mock(BukkitScheduler.class));
        TestHelper.setupLogger();
        PlatformAdapter platformAdapter = mock(PlatformAdapter.class, withSettings().lenient());

        // when - invoke private initialize(PlatformAdapter) - verify DI registration of BukkitCompatibilityAdapter
        // Initialization is expected to abort after DI registration on missing settings/DB; invokeMethod wraps the
        // failure in an IllegalStateException. Stub getListeners leniently to avoid an unnecessary stubbing check.
        given(platformAdapter.getListeners()).willReturn(EventRegistrationAdapter.getCommonListeners());
        java.lang.reflect.Method init = ReflectionTestUtils.getMethod(AuthMe.class, "initialize", PlatformAdapter.class);
        assertThrows(IllegalStateException.class,
            () -> ReflectionTestUtils.invokeMethod(init, authMe, platformAdapter));

        // then - injector must have been created and contain BukkitCompatibilityAdapter
        Injector injector = ReflectionTestUtils.getFieldValue(AuthMe.class, authMe, "injector");
        assertThat(injector, not(nullValue()));
        assertThat(injector.getIfAvailable(BukkitCompatibilityAdapter.class), not(nullValue()));
        assertThat(injector.getIfAvailable(BukkitCompatibilityAdapter.class), sameInstance((BukkitCompatibilityAdapter) platformAdapter));
        assertThat(injector.getIfAvailable(PlatformAdapter.class), sameInstance(platformAdapter));
    }

    @Test
    void shouldHandlePrematureShutdownGracefully() {
        // given
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        given(server.getScheduler()).willReturn(scheduler);

        // Make sure ConsoleLogger has no logger reference since that may happen on unexpected stops
        ReflectionTestUtils.setField(ConsoleLogger.class, null, "logger", null);

        // when
        authMe.onDisable();

        // then - no exceptions
        verify(scheduler).getActiveWorkers(); // via TaskCloser
    }

    @Test
    void shouldNotStartServicesTwiceWhenEnabledAgain() {
        // given - an already initialized plugin must not run the startup pipeline a second time
        Injector existingInjector = mock(Injector.class);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "injector", existingInjector);
        clearInvocations(server);

        // when
        authMe.onEnable();

        // then
        verifyNoInteractions(server);
        assertThat(ReflectionTestUtils.getFieldValue(AuthMe.class, authMe, "injector"), sameInstance(existingInjector));
    }

    @Test
    void shouldRegisterDuplicateListenerOnlyOnce() {
        // given
        Injector injector = mock(Injector.class);
        PlatformAdapter platformAdapter = mock(PlatformAdapter.class);
        PlayerListener playerListener = mock(PlayerListener.class);
        given(server.getPluginManager()).willReturn(pluginManager);
        given(injector.getSingleton(EventRegistrationAdapter.class)).willReturn(platformAdapter);
        given(platformAdapter.getListeners()).willReturn(List.of(PlayerListener.class, PlayerListener.class));
        given(injector.getSingleton(PlayerListener.class)).willReturn(playerListener);

        // when
        authMe.registerEventListeners(injector);

        // then
        verify(pluginManager).registerEvents(playerListener, authMe);
    }

    @Test
    void shouldCancelTasksSavePlayersAndReleaseStateOnDisable() throws InterruptedException {
        // given
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        given(server.getScheduler()).willReturn(scheduler);
        DataSource dataSource = mock(DataSource.class);
        CountDownLatch dataSourceClosed = new CountDownLatch(1);
        doAnswer(invocation -> {
            dataSourceClosed.countDown();
            return null;
        }).when(dataSource).closeConnection();
        BackupService backupService = mock(BackupService.class);
        OnShutdownPlayerSaver saver = mock(OnShutdownPlayerSaver.class);
        CancellableTask cleanupHandle = mock(CancellableTask.class);
        CancellableTask recallHandle = mock(CancellableTask.class);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "injector", mock(Injector.class));
        ReflectionTestUtils.setField(AuthMe.class, authMe, "database", dataSource);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "backupService", backupService);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "shutdownPlayerSaver", saver);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "cleanupTaskHandle", cleanupHandle);
        ReflectionTestUtils.setField(AuthMe.class, authMe, "recallEmailTaskHandle", recallHandle);
        AuthMeApi api = mock(AuthMeApi.class);
        ReflectionTestUtils.setField(AuthMeApi.class, api, "plugin", authMe);
        ReflectionTestUtils.setField(AuthMeApi.class, null, "singleton", api);

        // when
        authMe.onDisable();
        assertTrue(dataSourceClosed.await(2, TimeUnit.SECONDS));

        // then - recurring work stops before player data is saved and the database is closed
        verify(cleanupHandle).cancel();
        verify(recallHandle).cancel();
        verify(saver).saveAllPlayers();
        verify(backupService).doBackup(BackupService.BackupCause.STOP);
        verify(backupService).shutdown();
        verify(scheduler).getActiveWorkers();
        verify(dataSource).closeConnection();
        for (String field : List.of("injector", "settings", "database", "bukkitService", "commandHandler",
            "backupService", "logger", "shutdownPlayerSaver", "cleanupTaskHandle", "recallEmailTaskHandle")) {
            assertThat(field, ReflectionTestUtils.getFieldValue(AuthMe.class, authMe, field), nullValue());
        }
        assertThat(ReflectionTestUtils.getFieldValue(ConsoleLogger.class, null, "logger"), nullValue());

        // then - a stale API instance belonging to the disabled plugin is no longer reachable
        assertThat(AuthMeApi.getInstance(), nullValue());
    }
}
