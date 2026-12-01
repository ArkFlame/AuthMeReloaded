package fr.xephi.authme.process.changepassword;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.SessionService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link AsyncChangePassword}.
 */
@ExtendWith(MockitoExtension.class)
class AsyncChangePasswordTest {

    @InjectMocks
    private AsyncChangePassword asyncChangePassword;

    @Mock
    private CommonService commonService;
    @Mock
    private DataSource dataSource;
    @Mock
    private PlayerCache playerCache;
    @Mock
    private PasswordSecurity passwordSecurity;
    @Mock
    private SessionService sessionService;
    @Mock
    private CommandSender sender;

    @BeforeAll
    static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @Test
    void shouldRejectCommandForUnknownUser() {
        String player = "player";

        asyncChangePassword.changePasswordAsAdmin(sender, player, "password");

        verify(commonService).send(sender, MessageKey.UNKNOWN_USER);
        verify(dataSource, only()).isAuthAvailable(player);
    }

    @Test
    void shouldDoNothingIfPlayerIsNoLongerLoggedIn() {
        Player player = mockPlayerWithName("Bobby");
        given(playerCache.getAuth("bobby")).willReturn(null);

        asyncChangePassword.changePassword(player, "old", "new");

        verifyNoInteractions(passwordSecurity, dataSource, commonService);
    }

    @ParameterizedTest(name = "save successful={0}")
    @ValueSource(booleans = {true, false})
    void shouldOnlyUpdateCacheAfterSuccessfulSave(boolean saveSuccessful) {
        Player player = mockPlayerWithName("Bobby");
        PlayerAuth auth = PlayerAuth.builder().name("bobby")
            .password(new HashedPassword("old_hash")).build();
        HashedPassword hashedPassword = new HashedPassword("new_hash");
        given(playerCache.getAuth("bobby")).willReturn(auth);
        given(passwordSecurity.comparePassword(any(), any(), any())).willReturn(true);
        given(passwordSecurity.computeHash("new", "bobby")).willReturn(hashedPassword);
        given(dataSource.updatePassword("bobby", hashedPassword)).willReturn(saveSuccessful);

        asyncChangePassword.changePassword(player, "old", "new");

        verify(dataSource).updatePassword("bobby", hashedPassword);
        // The cached instance handed out by getAuth is never mutated in place.
        assertEquals("old_hash", auth.getPassword().getHash());
        if (saveSuccessful) {
            ArgumentCaptor<PlayerAuth> captor = ArgumentCaptor.forClass(PlayerAuth.class);
            verify(playerCache).updatePlayerIfPresent(captor.capture());
            assertEquals(hashedPassword, captor.getValue().getPassword());
            verify(sessionService).revokeSession("bobby");
        } else {
            verify(playerCache, never()).updatePlayerIfPresent(any(PlayerAuth.class));
            verify(sessionService, never()).revokeSession("bobby");
        }
        verify(commonService).send(player, saveSuccessful ? MessageKey.PASSWORD_CHANGED_SUCCESS : MessageKey.ERROR);
    }

    @Test
    void shouldRefreshCachedAuthAfterAdminChangeForOnlinePlayer() {
        String player = "bobby";
        String password = "newPass";
        PlayerAuth auth = PlayerAuth.builder().name(player)
            .password(new HashedPassword("old_hash")).build();
        given(playerCache.getAuth(player)).willReturn(auth);
        HashedPassword hashedPassword = new HashedPassword("new_hash");
        given(passwordSecurity.computeHash(password, player)).willReturn(hashedPassword);
        given(dataSource.updatePassword(player, hashedPassword)).willReturn(true);

        asyncChangePassword.changePasswordAsAdmin(sender, player, password);

        ArgumentCaptor<PlayerAuth> captor = ArgumentCaptor.forClass(PlayerAuth.class);
        verify(playerCache).updatePlayerIfPresent(captor.capture());
        assertEquals(hashedPassword, captor.getValue().getPassword());
        assertEquals("old_hash", auth.getPassword().getHash());
        verify(sessionService).revokeSession(player);
        verify(commonService).send(sender, MessageKey.PASSWORD_CHANGED_SUCCESS);
    }

    @ParameterizedTest(name = "logged in={0}, save successful={1}")
    @MethodSource("changePasswordCases")
    void shouldUpdatePassword(boolean loggedIn, boolean saveSuccessful, MessageKey expectedMessage) {
        String player = "my_user12";
        if (loggedIn) {
            given(playerCache.getAuth(player)).willReturn(
                PlayerAuth.builder().name(player).password(new HashedPassword("old")).build());
        } else {
            given(dataSource.isAuthAvailable(player)).willReturn(true);
        }

        HashedPassword hashedPassword = new HashedPassword("hash");
        given(passwordSecurity.computeHash("passPass", player)).willReturn(hashedPassword);
        given(dataSource.updatePassword(player, hashedPassword)).willReturn(saveSuccessful);

        asyncChangePassword.changePasswordAsAdmin(sender, player, "passPass");

        verify(commonService).send(sender, expectedMessage);
        verify(passwordSecurity).computeHash("passPass", player);
        verify(dataSource).updatePassword(player, hashedPassword);
        verify(sessionService, saveSuccessful ? times(1) : never()).revokeSession(player);
    }

    @Test
    void shouldCacheNewPasswordWhenJoinOccursDuringAdminChange() throws Exception {
        String name = "bobby";
        HashedPassword newHash = new HashedPassword("new_hash");
        PlayerAuth staleAuth = PlayerAuth.builder().name(name)
            .password(new HashedPassword("old_hash")).build();
        PlayerAuth freshAuth = PlayerAuth.builder().name(name).realName("fresh")
            .password(new HashedPassword("db_hash_before_write")).build();
        AtomicReference<PlayerAuth> cached = new AtomicReference<>(staleAuth);
        CountDownLatch writeStarted = new CountDownLatch(1);
        CountDownLatch releaseWrite = new CountDownLatch(1);

        given(playerCache.getAuth(name)).willAnswer(inv -> cached.get());
        willAnswer(inv -> {
            PlayerAuth updated = inv.getArgument(0);
            if (cached.get() != null) {
                cached.set(updated);
            }
            return null;
        }).given(playerCache).updatePlayerIfPresent(any(PlayerAuth.class));
        given(passwordSecurity.computeHash("newPass", name)).willReturn(newHash);
        given(dataSource.updatePassword(name, newHash)).willAnswer(inv -> {
            writeStarted.countDown();
            assertTrue(releaseWrite.await(5, TimeUnit.SECONDS), "DB write was not released");
            return true;
        });

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<?> change = executor.submit(() -> asyncChangePassword.changePasswordAsAdmin(sender, name, "newPass"));
        try {
            assertTrue(writeStarted.await(5, TimeUnit.SECONDS), "DB write was not reached");
            // Concurrent quit + join swaps in a fresh session object that still holds the pre-write password.
            cached.set(freshAuth);
            releaseWrite.countDown();
            change.get(5, TimeUnit.SECONDS);
        } finally {
            releaseWrite.countDown();
            executor.shutdownNow();
        }

        assertEquals("fresh", cached.get().getRealName(), "must copy the current cache entry, not a stale capture");
        assertEquals(newHash, cached.get().getPassword(), "new password must be cached");
        verify(sessionService).revokeSession(name);
        verify(commonService).send(sender, MessageKey.PASSWORD_CHANGED_SUCCESS);
    }

    private static Stream<Arguments> changePasswordCases() {
        return Stream.of(
            Arguments.of(true, true, MessageKey.PASSWORD_CHANGED_SUCCESS),
            Arguments.of(false, true, MessageKey.PASSWORD_CHANGED_SUCCESS),
            Arguments.of(true, false, MessageKey.ERROR));
    }
}
