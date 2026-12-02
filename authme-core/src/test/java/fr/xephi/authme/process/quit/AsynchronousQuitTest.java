package fr.xephi.authme.process.quit;

import java.util.concurrent.atomic.AtomicBoolean;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.data.VerificationCodeManager;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.limbo.LimboPlayer;
import fr.xephi.authme.data.limbo.LimboPlayerState;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.process.ProcessSharedActions;
import fr.xephi.authme.process.SyncProcessManager;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogStateService;
import fr.xephi.authme.service.PasswordRecoveryService;
import fr.xephi.authme.service.PremiumLoginVerifier;
import fr.xephi.authme.service.TeleportationService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.SpawnLoader;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static fr.xephi.authme.process.ProcessTestFixtures.mockPlayer;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link AsynchronousQuit}.
 */
@ExtendWith(MockitoExtension.class)
class AsynchronousQuitTest {

    @InjectMocks
    private AsynchronousQuit asynchronousQuit;

    @Mock
    private AuthMe plugin;
    @Mock
    private DataSource database;
    @Mock
    private CommonService service;
    @Mock
    private PlayerCache playerCache;
    @Mock
    private SpawnLoader spawnLoader;
    @Mock
    private ValidationService validationService;
    @Mock
    private VerificationCodeManager codeManager;
    @Mock
    private TeleportationService teleportationService;
    @Mock
    private DialogStateService dialogStateService;
    @Mock
    private ProxySessionManager proxySessionManager;
    @Mock
    private PremiumLoginVerifier premiumLoginVerifier;
    @Mock
    private PasswordRecoveryService passwordRecoveryService;
    @Mock
    private SyncProcessManager syncProcessManager;
    @Mock
    private LimboService limboService;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @Test
    void shouldDropAutoLoginGrantsOnQuit() {
        Player player = mockPlayerWithName("Bobby");

        asynchronousQuit.processQuit(player);

        verify(proxySessionManager).removeLoginRequest("bobby");
        verify(premiumLoginVerifier).removeVerified("bobby");
        verify(passwordRecoveryService).removeFromSuccessfulRecovery(player);
        verify(playerCache).removePlayer("bobby");
    }

    @Test
    void shouldUseSingleCacheLookupAndSkipDatasourceWorkForUnauthenticatedQuit() {
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");

        asynchronousQuit.processQuit(player);

        verify(playerCache, times(1)).getAuth("bobby");
        verify(playerCache, never()).isAuthenticated(anyString());
        verifyNoInteractions(database);
    }

    @Test
    void shouldWriteAllQuitStateInOneDatasourceCall() {
        Player player = mockLoggedInPlayer();
        given(service.getProperty(PluginSettings.SESSIONS_ENABLED)).willReturn(false);
        given(service.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(true);
        World world = mock(World.class);
        given(world.getName()).willReturn("world");
        given(spawnLoader.getPlayerLocationOrSpawn(player)).willReturn(new Location(world, 10.5, 64.0, -20.25));

        asynchronousQuit.processQuit(player);

        ArgumentCaptor<PlayerAuth> written = ArgumentCaptor.forClass(PlayerAuth.class);
        verify(database, times(1)).updateOnQuit(written.capture());
        verify(database, never()).updateSession(any(PlayerAuth.class));
        verify(database, never()).updateQuitLoc(any(PlayerAuth.class));
        verify(database, never()).setUnlogged("bobby");
        verify(database, never()).revokeSession("bobby");
        verify(database, times(1)).invalidateCache("bobby");
        assertEquals("bobby", written.getValue().getNickname());
        assertEquals("Bobby", written.getValue().getRealName());
        assertEquals("203.0.113.5", written.getValue().getLastIp());
        assertEquals(10.5, written.getValue().getQuitLocX());
        assertEquals(64.0, written.getValue().getQuitLocY());
        assertEquals(-20.25, written.getValue().getQuitLocZ());
        assertEquals("world", written.getValue().getWorld());
    }

    @Test
    void shouldPreserveSessionWhenSessionsEnabled() {
        Player player = mockLoggedInPlayer();
        given(service.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(false);

        asynchronousQuit.processQuit(player);

        verify(database).updateSession(any(PlayerAuth.class));
        verify(database).setUnlogged("bobby");
        verify(database, never()).updateOnQuit(any(PlayerAuth.class));
        verify(database, never()).revokeSession("bobby");
    }

    @Test
    void shouldUnauthenticatePlayerEvenIfQuitUpdateFails() {
        Player player = mockLoggedInPlayer();
        given(service.getProperty(PluginSettings.SESSIONS_ENABLED)).willReturn(false);
        given(service.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(false);
        doThrow(IllegalStateException.class).when(database).updateOnQuit(any(PlayerAuth.class));

        assertThrows(IllegalStateException.class, () -> asynchronousQuit.processQuit(player));

        verify(playerCache).removePlayer("bobby");
        verify(database).invalidateCache("bobby");
    }

    @Test
    void shouldResetPendingLimboStateOnQuit() {
        Player player = mockLoggedInPlayer();
        LimboPlayer limbo = mock(LimboPlayer.class);
        given(limboService.getLimboPlayer(player)).willReturn(limbo);

        asynchronousQuit.processQuit(player);

        // The password was accepted but the 2FA step was pending: the next connection must start over.
        verify(limbo).setState(LimboPlayerState.PASSWORD_REQUIRED);
    }

    @Test
    void shouldUnauthenticatePlayerEvenIfAnEarlyQuitStepThrows() {
        // Plain mock: mockLoggedInPlayer() stubs the address, which an early throw never reads.
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");
        doThrow(IllegalStateException.class).when(passwordRecoveryService).removeFromSuccessfulRecovery(player);

        assertThrows(IllegalStateException.class, () -> asynchronousQuit.processQuit(player));

        // Fail closed: a throw before the datasource step must not leave the name authenticated.
        verify(playerCache).removePlayer("bobby");
    }

    @Test
    void shouldContinueQuitIfQuitLocationCannotBeSaved() {
        Player player = mockLoggedInPlayer();
        given(service.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(true);
        given(spawnLoader.getPlayerLocationOrSpawn(player)).willThrow(IllegalStateException.class);

        asynchronousQuit.processQuit(player);

        verify(database, never()).updateQuitLoc(any(PlayerAuth.class));
        verify(database).updateSession(any(PlayerAuth.class));
        verify(playerCache).removePlayer("bobby");
    }

    @Test
    void shouldKeepSessionUpdateWhenAddressIsAlreadyGone() {
        Player player = mockPlayerWithName("Bobby");
        given(player.getAddress()).willReturn(null);
        given(playerCache.getAuth("bobby")).willReturn(
            PlayerAuth.builder().name("bobby").lastIp("203.0.113.5").build());
        given(service.getProperty(PluginSettings.SESSIONS_ENABLED)).willReturn(true);
        given(service.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(false);

        asynchronousQuit.processQuit(player);

        verify(database).updateSession(org.mockito.ArgumentMatchers.argThat(
            auth -> "203.0.113.5".equals(auth.getLastIp())));
        verify(database, never()).revokeSession("bobby");
        verify(playerCache).removePlayer("bobby");
    }

    @Test
    void shouldMarkQuitInProgressUntilCleanupFinishes() {
        Player player = mockLoggedInPlayer();
        given(service.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(false);
        AtomicBoolean markedDuringUpdate = new AtomicBoolean();
        doAnswer(invocation -> {
            markedDuringUpdate.set(ProcessSharedActions.isQuitting("Bobby"));
            return null;
        }).when(database).updateSession(any(PlayerAuth.class));

        asynchronousQuit.processQuit(player);

        assertTrue(markedDuringUpdate.get());
        assertFalse(ProcessSharedActions.isQuitting("Bobby"));
    }

    @Test
    void shouldInvalidateCacheEvenWhenUnloggedUpdateFails() {
        Player player = mockLoggedInPlayer();
        given(service.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(false);
        doThrow(new IllegalStateException("database unavailable")).when(database).setUnlogged("bobby");

        assertThrows(IllegalStateException.class, () -> asynchronousQuit.processQuit(player));

        verify(playerCache).removePlayer("bobby");
        verify(database).invalidateCache("bobby");
        verify(database, never()).updateOnQuit(any(PlayerAuth.class));
        assertFalse(ProcessSharedActions.isQuitting("Bobby"));
    }

    @Test
    void shouldIgnoreDuplicateQuitForPlayerAlreadyQuitting() {
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bobby");
        ProcessSharedActions.beginQuit("Bobby");
        try {
            asynchronousQuit.processQuit(player);
            verifyNoInteractions(database, playerCache, proxySessionManager);
        } finally {
            ProcessSharedActions.endQuit("Bobby");
        }
    }

    private Player mockLoggedInPlayer() {
        Player player = mockPlayer("Bobby", "203.0.113.5");
        lenient().when(playerCache.isAuthenticated("bobby")).thenReturn(true);
        lenient().when(playerCache.getAuth("bobby")).thenReturn(PlayerAuth.builder().name("bobby").build());
        lenient().when(service.getProperty(PluginSettings.SESSIONS_ENABLED)).thenReturn(true);
        return player;
    }
}
