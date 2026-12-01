package fr.xephi.authme.service;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.mail.EmailService;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.settings.properties.EmailSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Tests for {@link PasswordRecoveryService}.
 */
@ExtendWith(MockitoExtension.class)
class PasswordRecoveryServiceTest {

    private static final String NAME = "Carl";
    private static final String EMAIL = "test@example.com";

    @InjectMocks
    private PasswordRecoveryService recoveryService;

    @Mock
    private CommonService commonService;

    @Mock
    private RecoveryCodeService codeService;

    @Mock
    private DataSource dataSource;

    @Mock
    private EmailService emailService;

    @Mock
    private PasswordSecurity passwordSecurity;

    @Mock
    private Messages messages;

    @Mock
    private PlayerCache playerCache;

    @Mock
    private SessionService sessionService;

    @BeforeAll
    static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void runPostConstructMethod() {
        given(commonService.getProperty(SecuritySettings.EMAIL_RECOVERY_COOLDOWN_SECONDS)).willReturn(40);
        given(commonService.getProperty(SecuritySettings.PASSWORD_CHANGE_TIMEOUT)).willReturn(2);
        ReflectionTestUtils.invokePostConstructMethods(recoveryService);
    }

    @Test
    void shouldSendRecoveryCode() {
        // given
        Player player = mockPlayerWithName(NAME);
        String code = "qwerty";
        given(codeService.generateCode(NAME)).willReturn(code);
        given(emailService.sendRecoveryCode(NAME, EMAIL, code)).willReturn(true);

        // when
        recoveryService.createAndSendRecoveryCode(player, EMAIL);

        // then
        verify(codeService).generateCode(NAME);
        verify(emailService).sendRecoveryCode(NAME, EMAIL, code);
        verify(commonService).send(player, MessageKey.RECOVERY_CODE_SENT);
    }

    @Test
    void shouldDiscardRecoveryCodeWhenMailFails() {
        Player player = mockPlayerWithName(NAME);
        String code = "qwerty";
        given(codeService.generateCode(NAME)).willReturn(code);
        given(emailService.sendRecoveryCode(NAME, EMAIL, code)).willReturn(false);

        recoveryService.createAndSendRecoveryCode(player, EMAIL);

        verify(codeService).removeCode(NAME);
        verify(commonService).send(player, MessageKey.EMAIL_SEND_FAILURE);
        verify(commonService, never()).send(player, MessageKey.RECOVERY_CODE_SENT);
        assertThat(recoveryService.isOnEmailCooldown(player), equalTo(false));
    }

    @Test
    void shouldSendNewPasswordAndThenSaveIt() {
        // given
        HashedPassword hash = new HashedPassword("new-hash");
        Player player = givenNewPasswordSetup(true, hash);
        given(dataSource.updatePassword(NAME, hash)).willReturn(true);

        // when
        recoveryService.generateAndSendNewPassword(player, EMAIL);

        // then
        ArgumentCaptor<String> passwordCaptor = ArgumentCaptor.forClass(String.class);
        InOrder inOrder = inOrder(emailService, dataSource);
        inOrder.verify(emailService).sendPasswordMail(eq(NAME), eq(EMAIL), passwordCaptor.capture());
        inOrder.verify(dataSource).updatePassword(NAME, hash);
        verify(passwordSecurity).computeHash(passwordCaptor.getValue(), NAME);
        verify(commonService).send(player, MessageKey.RECOVERY_EMAIL_SENT_MESSAGE);
    }

    @Test
    void shouldNotChangePasswordIfNewPasswordMailCannotBeSent() {
        // given
        Player player = givenNewPasswordSetup(false, new HashedPassword("new-hash"));

        // when
        recoveryService.generateAndSendNewPassword(player, EMAIL);

        // then
        verify(dataSource, never()).updatePassword(anyString(), any(HashedPassword.class));
        verify(commonService).send(player, MessageKey.EMAIL_SEND_FAILURE);
        verify(commonService, never()).send(player, MessageKey.RECOVERY_EMAIL_SENT_MESSAGE);
    }

    @Test
    void shouldReportErrorIfNewPasswordCannotBeSaved() {
        // given
        HashedPassword hash = new HashedPassword("new-hash");
        Player player = givenNewPasswordSetup(true, hash);
        given(dataSource.updatePassword(NAME, hash)).willReturn(false);

        // when
        recoveryService.generateAndSendNewPassword(player, EMAIL);

        // then
        verify(commonService).send(player, MessageKey.ERROR);
        verify(commonService, never()).send(player, MessageKey.RECOVERY_EMAIL_SENT_MESSAGE);
    }

    @Test
    void shouldRevokeSessionAndRefreshCacheAfterPasswordChangeIsSaved() {
        // given
        HashedPassword hash = new HashedPassword("new-hash");
        Player player = givenNewPasswordSetup(true, hash);
        given(dataSource.updatePassword(NAME, hash)).willReturn(true);
        PlayerAuth cachedAuth = PlayerAuth.builder().name(NAME).build();
        given(playerCache.getAuth("carl")).willReturn(cachedAuth);

        // when
        recoveryService.generateAndSendNewPassword(player, EMAIL);

        // then
        verify(playerCache).getAuth("carl");
        // The old reference is not mutated; the cache receives a copy with the new hash.
        ArgumentCaptor<PlayerAuth> captor = ArgumentCaptor.forClass(PlayerAuth.class);
        verify(playerCache).updatePlayerIfPresent(captor.capture());
        assertThat(captor.getValue().getPassword(), sameInstance(hash));
        assertThat(cachedAuth.getPassword(), not(sameInstance(hash)));
        verify(sessionService).revokeSession("carl");
    }

    @Test
    void shouldKeepSessionAndCacheWhenPasswordCannotBeSaved() {
        // given
        HashedPassword hash = new HashedPassword("new-hash");
        Player player = givenNewPasswordSetup(true, hash);
        given(dataSource.updatePassword(NAME, hash)).willReturn(false);

        // when
        recoveryService.generateAndSendNewPassword(player, EMAIL);

        // then
        verifyNoInteractions(playerCache, sessionService);
    }

    @Test
    void shouldKeepTrackOfSuccessfulRecoversByIp() {
        // given
        Player bobby = TestPlayerFactory.mockPlayerWithNameAndIp("bobby", "192.168.8.8");
        Player bobby2 = TestPlayerFactory.mockPlayerWithNameAndIp("bobby", "127.0.0.1");
        Player other = TestPlayerFactory.mockPlayerWithNameAndIp("other", "192.168.8.8");

        // when
        recoveryService.addSuccessfulRecovery(bobby);

        // then
        assertThat(recoveryService.canChangePassword(bobby), equalTo(true));
        assertThat(recoveryService.canChangePassword(bobby2), equalTo(false));
        assertThat(recoveryService.canChangePassword(other), equalTo(false));
    }

    @Test
    void shouldMatchSuccessfulRecoveryCaseInsensitively() {
        Player added = TestPlayerFactory.mockPlayerWithNameAndIp("Bobby", "192.168.8.8");
        Player lookedUp = TestPlayerFactory.mockPlayerWithNameAndIp("bobby", "192.168.8.8");

        recoveryService.addSuccessfulRecovery(added);

        assertThat(recoveryService.canChangePassword(lookedUp), equalTo(true));

        recoveryService.removeFromSuccessfulRecovery(added);
        assertThat(recoveryService.canChangePassword(lookedUp), equalTo(false));
    }

    @Test
    void shouldRemovePlayerFromSuccessfulRecovers() {
        // given
        Player bobby = TestPlayerFactory.mockPlayerWithNameAndIp("bobby", "192.168.8.8");
        recoveryService.addSuccessfulRecovery(bobby);

        Player other = TestPlayerFactory.mockPlayerWithNameAndIp("other", "8.8.8.8");
        recoveryService.addSuccessfulRecovery(other);

        // when
        recoveryService.removeFromSuccessfulRecovery(other);

        // then
        assertThat(recoveryService.canChangePassword(bobby), equalTo(true));
        assertThat(recoveryService.canChangePassword(other), equalTo(false));
    }

    private Player givenNewPasswordSetup(boolean mailSent, HashedPassword hash) {
        Player player = mockPlayerWithName(NAME);
        given(commonService.getProperty(EmailSettings.RECOVERY_PASSWORD_LENGTH)).willReturn(12);
        given(passwordSecurity.computeHash(anyString(), eq(NAME))).willReturn(hash);
        given(emailService.sendPasswordMail(eq(NAME), eq(EMAIL), anyString())).willReturn(mailSent);
        return player;
    }

}
