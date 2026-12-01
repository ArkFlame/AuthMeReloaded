package fr.xephi.authme.process.email;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.PendingEmailVerificationCache;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link AsyncConfirmEmail}.
 */
@ExtendWith(MockitoExtension.class)
class AsyncConfirmEmailTest {

    @InjectMocks
    private AsyncConfirmEmail asyncConfirmEmail;

    @Mock
    private Player player;
    @Mock
    private CommonService service;
    @Mock
    private PlayerCache playerCache;
    @Mock
    private DataSource dataSource;
    @Mock
    private PendingEmailVerificationCache pendingEmailVerificationCache;

    @BeforeEach
    void setUpLogger() {
        TestHelper.setupLogger();
    }

    private void givenMatchingPendingEntry(String code) {
        given(player.getName()).willReturn("TestEr");
        PendingEmailVerificationCache.PendingEntry entry =
            new PendingEmailVerificationCache.PendingEntry("new@mail.example", code);
        given(pendingEmailVerificationCache.getEntry("TestEr")).willReturn(entry);
    }

    @ParameterizedTest(name = "save successful={0}")
    @CsvSource({"true, EMAIL_CONFIRM_SUCCESS", "false, ERROR"})
    void shouldPersistConfirmedEmail(boolean saveSuccessful, MessageKey expectedMessage) {
        givenMatchingPendingEntry("123456");
        PlayerAuth auth = PlayerAuth.builder().name("tester").build();
        given(playerCache.getAuth("tester")).willReturn(auth);
        given(dataSource.updateEmail(any(PlayerAuth.class))).willReturn(saveSuccessful);

        asyncConfirmEmail.confirmEmail(player, "123456");

        verify(dataSource).updateEmail(any(PlayerAuth.class));
        verify(service).send(player, expectedMessage);
        if (saveSuccessful) {
            ArgumentCaptor<PlayerAuth> captor = ArgumentCaptor.forClass(PlayerAuth.class);
            verify(playerCache).updatePlayerIfPresent(captor.capture());
            assertEquals("new@mail.example", captor.getValue().getEmail());
            assertEquals(null, auth.getEmail());
            verify(pendingEmailVerificationCache).removePending("TestEr");
        } else {
            verify(pendingEmailVerificationCache, never()).removePending("TestEr");
        }
    }

    @Test
    void shouldDiscardPendingEmailAfterTooManyWrongCodes() {
        givenMatchingPendingEntry("123456");
        given(playerCache.getAuth("tester")).willReturn(mock(PlayerAuth.class));

        for (int i = 0; i < 4; i++) {
            asyncConfirmEmail.confirmEmail(player, "000000");
        }
        verify(pendingEmailVerificationCache, never()).removePending("TestEr");

        asyncConfirmEmail.confirmEmail(player, "000000");

        verify(pendingEmailVerificationCache).removePending("TestEr");
        verify(service, org.mockito.Mockito.times(4)).send(player, MessageKey.EMAIL_CONFIRM_WRONG_CODE);
        verify(service).send(player, MessageKey.EMAIL_CONFIRM_CODE_EXPIRED);
        verify(dataSource, never()).updateEmail(any(PlayerAuth.class));
    }

    @Test
    void shouldNotFailWhenCachedAuthIsGoneAfterAuthenticationCheck() {
        given(player.getName()).willReturn("TestEr");
        given(playerCache.getAuth("tester")).willReturn(null);

        asyncConfirmEmail.confirmEmail(player, "123456");

        verify(dataSource, never()).updateEmail(any(PlayerAuth.class));
        verify(pendingEmailVerificationCache, never()).removePending("TestEr");
    }

    @Test
    void shouldNotAcceptTheSameCodeTwice() {
        given(player.getName()).willReturn("TestEr");
        PendingEmailVerificationCache.PendingEntry entry =
            new PendingEmailVerificationCache.PendingEntry("new@mail.example", "123456");
        given(pendingEmailVerificationCache.getEntry("TestEr")).willReturn(entry, null);
        PlayerAuth auth = PlayerAuth.builder().name("tester").build();
        given(playerCache.getAuth("tester")).willReturn(auth);
        given(dataSource.updateEmail(any(PlayerAuth.class))).willReturn(true);

        asyncConfirmEmail.confirmEmail(player, "123456");
        asyncConfirmEmail.confirmEmail(player, "123456");

        verify(dataSource, times(1)).updateEmail(any(PlayerAuth.class));
        verify(pendingEmailVerificationCache, times(1)).removePending("TestEr");
        verify(service).send(player, MessageKey.EMAIL_CONFIRM_SUCCESS);
        verify(service).send(player, MessageKey.EMAIL_CONFIRM_CODE_EXPIRED);
    }

    @Test
    void shouldKeepPendingEntryWhenEmailSaveThrows() {
        given(player.getName()).willReturn("TestEr");
        PendingEmailVerificationCache.PendingEntry entry =
            new PendingEmailVerificationCache.PendingEntry("new@mail.example", "123456");
        given(pendingEmailVerificationCache.getEntry("TestEr")).willReturn(entry);
        PlayerAuth auth = mock(PlayerAuth.class);
        given(playerCache.getAuth("tester")).willReturn(auth);
        given(dataSource.updateEmail(any(PlayerAuth.class))).willThrow(new IllegalStateException("db down"));

        asyncConfirmEmail.confirmEmail(player, "123456");

        // The cached auth is never mutated before a successful write.
        verify(auth, never()).setEmail(any());
        verify(service).send(player, MessageKey.ERROR);
        verify(pendingEmailVerificationCache, never()).removePending("TestEr");
    }
}
