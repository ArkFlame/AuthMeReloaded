package fr.xephi.authme.data;

import ch.jalu.datasourcecolumns.data.DataSourceValueImpl;
import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.data.ConcurrentTestSupport;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.mail.EmailService;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.permission.PlayerPermission;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static fr.xephi.authme.data.ConcurrentTestSupport.runConcurrently;
import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToRunTaskAsynchronously;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link VerificationCodeManager}.
 */
@ExtendWith(MockitoExtension.class)
class VerificationCodeManagerTest {

    private static final String PLAYER = "ILoveTests";
    private static final String EMAIL = "ilovetests@test.com";

    @Mock
    private Settings settings;

    @Mock
    private DataSource dataSource;

    @Mock
    private EmailService emailService;

    @Mock
    private PermissionsManager permissionsManager;

    @Mock
    private BukkitService bukkitService;

    @Captor
    private ArgumentCaptor<Runnable> runnableCaptor;

    @BeforeEach
    void setUpBasicBehavior() {
        given(settings.getProperty(SecuritySettings.VERIFICATION_CODE_EXPIRATION_MINUTES)).willReturn(1);
    }

    @Test
    void shouldRequireVerification() {
        // given
        given(emailService.hasAllInformation()).willReturn(true);
        Player player1 = mockPlayerWithName(PLAYER);
        given(dataSource.getEmail(PLAYER)).willReturn(DataSourceValueImpl.of(EMAIL));
        given(permissionsManager.hasPermission(player1, PlayerPermission.VERIFICATION_CODE)).willReturn(true);
        Player player2 = mockPlayerWithName("StillLovingTests");

        VerificationCodeManager codeManager = createCodeManager();
        codeManager.verify("StillLovingTests");

        // when
        boolean test1 = codeManager.isVerificationRequired(player1);
        boolean test2 = codeManager.isVerificationRequired(player2);

        // then
        assertThat(test1, equalTo(true));
        assertThat(test2, equalTo(false));
        verify(dataSource, only()).getEmail(PLAYER);
        verify(permissionsManager, only()).hasPermission(player1, PlayerPermission.VERIFICATION_CODE);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldNotRequireVerificationWhenCheckFails(boolean emailSettingsComplete) {
        // given
        given(emailService.hasAllInformation()).willReturn(emailSettingsComplete);
        Player player = mockPlayerWithName(PLAYER);
        if (emailSettingsComplete) {
            given(permissionsManager.hasPermission(player, PlayerPermission.VERIFICATION_CODE)).willReturn(false);
        }
        VerificationCodeManager codeManager = createCodeManager();

        // when
        boolean result = codeManager.isVerificationRequired(player);

        // then
        assertThat(result, equalTo(false));
        if (emailSettingsComplete) {
            verify(permissionsManager).hasPermission(player, PlayerPermission.VERIFICATION_CODE);
            verifyNoInteractions(dataSource);
        } else {
            verifyNoInteractions(permissionsManager, dataSource);
        }
    }

    @Test
    void shouldGenerateAndRequireCode() {
        // given
        given(emailService.hasAllInformation()).willReturn(true);
        given(dataSource.getEmail(PLAYER)).willReturn(DataSourceValueImpl.of(EMAIL));
        given(emailService.sendVerificationMail(eq(PLAYER), eq(EMAIL), anyString())).willReturn(true);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        VerificationCodeManager codeManager1 = createCodeManager();
        VerificationCodeManager codeManager2 = createCodeManager();
        codeManager2.codeExistOrGenerateNew(PLAYER);

        // then
        assertThat(codeManager1.hasCode(PLAYER), equalTo(false));
        assertThat(codeManager2.hasCode(PLAYER), equalTo(true));
        assertThat(codeManager1.isCodeRequired(PLAYER), equalTo(false));
        assertThat(codeManager2.isCodeRequired(PLAYER), equalTo(true));
    }

    @Test
    void shouldLookupEmailOnlyInAsyncTask() {
        // given
        VerificationCodeManager codeManager = createCodeManager();

        // when
        codeManager.codeExistOrGenerateNew(PLAYER);
        codeManager.codeExistOrGenerateNew(PLAYER);

        // then
        verify(bukkitService).runTaskAsynchronously(runnableCaptor.capture());
        verifyNoInteractions(dataSource);
        verify(emailService, only()).hasAllInformation();

        given(dataSource.getEmail(PLAYER)).willReturn(DataSourceValueImpl.of(EMAIL));
        given(emailService.sendVerificationMail(eq(PLAYER), eq(EMAIL), anyString())).willReturn(true);
        runnableCaptor.getValue().run();

        assertThat(codeManager.hasCode(PLAYER), equalTo(true));
        verify(dataSource).getEmail(PLAYER);
        verify(emailService).sendVerificationMail(eq(PLAYER), eq(EMAIL), anyString());
    }

    @Test
    void shouldNotStoreCodeIfEmailSendFails() {
        // given
        given(dataSource.getEmail(PLAYER)).willReturn(DataSourceValueImpl.of(EMAIL));
        given(emailService.sendVerificationMail(eq(PLAYER), eq(EMAIL), anyString())).willReturn(false);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        VerificationCodeManager codeManager = createCodeManager();

        // when
        codeManager.codeExistOrGenerateNew(PLAYER);

        // then
        assertThat(codeManager.hasCode(PLAYER), equalTo(false));
        assertThat(codeManager.checkCode(PLAYER, "193458"), equalTo(false));
    }

    @Test
    void shouldDiscardCodeAfterTooManyWrongAttempts() {
        // given
        given(emailService.hasAllInformation()).willReturn(true);
        given(dataSource.getEmail(PLAYER)).willReturn(DataSourceValueImpl.of(EMAIL));
        given(emailService.sendVerificationMail(eq(PLAYER), eq(EMAIL), anyString())).willReturn(true);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        VerificationCodeManager codeManager = createCodeManager();
        codeManager.codeExistOrGenerateNew(PLAYER);
        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationMail(eq(PLAYER), eq(EMAIL), codeCaptor.capture());
        String realCode = codeCaptor.getValue();
        String wrongCode = "1".equals(realCode.substring(0, 1)) ? "000000" : "111111";

        // when
        for (int i = 0; i < 4; i++) {
            assertThat(codeManager.checkCode(PLAYER, wrongCode), equalTo(false));
        }
        assertThat(codeManager.hasCode(PLAYER), equalTo(true));
        assertThat(codeManager.checkCode(PLAYER, wrongCode), equalTo(false));

        // then: even the real code no longer works
        assertThat(codeManager.hasCode(PLAYER), equalTo(false));
        assertThat(codeManager.checkCode(PLAYER, realCode), equalTo(false));
    }

    @Test
    void shouldDiscardAllTransientStateOnUnverify() {
        // given
        given(emailService.hasAllInformation()).willReturn(true);
        given(dataSource.getEmail(PLAYER)).willReturn(DataSourceValueImpl.of(EMAIL));
        given(emailService.sendVerificationMail(eq(PLAYER), eq(EMAIL), anyString())).willReturn(true);
        Player player = mockPlayerWithName(PLAYER);
        given(permissionsManager.hasPermission(player, PlayerPermission.VERIFICATION_CODE)).willReturn(true);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        VerificationCodeManager codeManager = createCodeManager();
        codeManager.codeExistOrGenerateNew(PLAYER);
        codeManager.verify(PLAYER);
        assertThat(codeManager.hasCode(PLAYER), equalTo(true));
        assertThat(codeManager.isVerificationRequired(player), equalTo(false));
        // when
        codeManager.unverify(PLAYER.toUpperCase(Locale.ROOT));
        // then
        assertThat(codeManager.hasCode(PLAYER), equalTo(false));
        assertThat(codeManager.isCodeRequired(PLAYER), equalTo(false));
        assertThat(codeManager.isVerificationRequired(player), equalTo(true));
    }
    @Test
    void shouldNotThrowForNullCode() {
        // given
        VerificationCodeManager codeManager = createCodeManager();

        // when / then
        assertThat(codeManager.checkCode(PLAYER, null), equalTo(false));
    }

    @Test
    void shouldAcceptVerificationCodeOnlyOnceUnderConcurrentChecks() throws Exception {
        // given
        given(emailService.hasAllInformation()).willReturn(true);
        given(dataSource.getEmail(PLAYER)).willReturn(DataSourceValueImpl.of(EMAIL));
        given(emailService.sendVerificationMail(eq(PLAYER), eq(EMAIL), anyString())).willReturn(true);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        VerificationCodeManager codeManager = createCodeManager();
        codeManager.codeExistOrGenerateNew(PLAYER);
        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationMail(eq(PLAYER), eq(EMAIL), codeCaptor.capture());
        String realCode = codeCaptor.getValue();

        // when
        int accepted = ConcurrentTestSupport.countAccepted(8, () -> codeManager.checkCode(PLAYER, realCode));

        // then
        assertThat(accepted, equalTo(1));
    }

    @Test
    void shouldReportWrongCode() {
        VerificationCodeManager codeManager = createManagerWithGeneratedCode();
        String realCode = generateCode(codeManager);
        String wrongCode = "1".equals(realCode.substring(0, 1)) ? "000000" : "111111";

        assertThat(codeManager.checkCodeDetailed(PLAYER, wrongCode),
            equalTo(VerificationCodeManager.Result.WRONG));
        assertThat(codeManager.hasCode(PLAYER), equalTo(true));
    }

    @Test
    void shouldNotCountRetryOfConsumedCodeAsFailedAttempt() {
        VerificationCodeManager codeManager = createManagerWithGeneratedCode();
        String realCode = generateCode(codeManager);

        assertThat(codeManager.checkCodeDetailed(PLAYER, realCode),
            equalTo(VerificationCodeManager.Result.SUCCESS));
        assertThat(codeManager.hasCode(PLAYER), equalTo(false));

        // A benign double-submit must never consume the failed-attempt budget or lock the player out.
        for (int i = 0; i < 10; ++i) {
            assertThat(codeManager.checkCodeDetailed(PLAYER, realCode),
                equalTo(VerificationCodeManager.Result.CONSUMED));
        }
        assertThat(codeManager.checkCode(PLAYER, realCode), equalTo(false));
    }

    @Test
    void shouldReportExpiredCode() {
        given(settings.getProperty(SecuritySettings.VERIFICATION_CODE_EXPIRATION_MINUTES)).willReturn(0);
        VerificationCodeManager codeManager = createManagerWithGeneratedCode();
        String realCode = generateCode(codeManager);

        assertThat(codeManager.checkCodeDetailed(PLAYER, realCode),
            equalTo(VerificationCodeManager.Result.EXPIRED));
        assertThat(codeManager.hasCode(PLAYER), equalTo(false));
        // Repeated attempts on an expired code must not build up a lockout either.
        assertThat(codeManager.checkCodeDetailed(PLAYER, realCode),
            equalTo(VerificationCodeManager.Result.EXPIRED));
    }

    @Test
    void shouldRejectCodeAfterUnverify() {
        VerificationCodeManager codeManager = createManagerWithGeneratedCode();
        String realCode = generateCode(codeManager);
        codeManager.verify(PLAYER);

        codeManager.unverify(PLAYER.toUpperCase(Locale.ROOT));

        assertThat(codeManager.checkCodeDetailed(PLAYER, realCode),
            equalTo(VerificationCodeManager.Result.EXPIRED));
        assertThat(codeManager.hasCode(PLAYER), equalTo(false));
    }

    @Test
    void shouldLockOutAfterMaxWrongAttempts() {
        VerificationCodeManager codeManager = createManagerWithGeneratedCode();
        String realCode = generateCode(codeManager);
        String wrongCode = "1".equals(realCode.substring(0, 1)) ? "000000" : "111111";

        for (int i = 0; i < 4; ++i) {
            assertThat(codeManager.checkCodeDetailed(PLAYER, wrongCode),
                equalTo(VerificationCodeManager.Result.WRONG));
        }
        assertThat(codeManager.hasCode(PLAYER), equalTo(true));
        assertThat(codeManager.checkCodeDetailed(PLAYER, wrongCode),
            equalTo(VerificationCodeManager.Result.WRONG));

        // Once locked out, even the correct code can no longer be replayed.
        assertThat(codeManager.hasCode(PLAYER), equalTo(false));
        assertThat(codeManager.checkCodeDetailed(PLAYER, realCode),
            equalTo(VerificationCodeManager.Result.EXPIRED));
    }

    @Test
    void shouldReportSingleSuccessAndConsumedRetriesUnderConcurrentChecks() throws Exception {
        VerificationCodeManager codeManager = createManagerWithGeneratedCode();
        String realCode = generateCode(codeManager);

        List<VerificationCodeManager.Result> results = runConcurrently(8,
            () -> codeManager.checkCodeDetailed(PLAYER, realCode));

        assertThat(results.stream().filter(r -> r == VerificationCodeManager.Result.SUCCESS).count(), equalTo(1L));
        assertThat(results.stream().allMatch(r -> r == VerificationCodeManager.Result.SUCCESS
            || r == VerificationCodeManager.Result.CONSUMED), equalTo(true));
    }

    @Test
    void shouldNotPublishCodeWhenUnverifyHappensDuringGeneration() throws InterruptedException {
        CountDownLatch mailInFlight = new CountDownLatch(1);
        CountDownLatch releaseMail = new CountDownLatch(1);
        AtomicReference<String> sentCode = new AtomicReference<>();
        given(dataSource.getEmail(PLAYER)).willReturn(DataSourceValueImpl.of(EMAIL));
        doAnswer(invocation -> {
            sentCode.set(invocation.getArgument(2));
            mailInFlight.countDown();
            if (!releaseMail.await(3, TimeUnit.SECONDS)) {
                Thread.currentThread().interrupt();
            }
            return true;
        }).when(emailService).sendVerificationMail(eq(PLAYER), eq(EMAIL), anyString());
        VerificationCodeManager codeManager = createCodeManager();

        codeManager.codeExistOrGenerateNew(PLAYER);
        verify(bukkitService).runTaskAsynchronously(runnableCaptor.capture());
        Thread generation = new Thread(runnableCaptor.getValue(), "test-code-generation");
        generation.setDaemon(true);
        generation.start();
        assertThat(mailInFlight.await(3, TimeUnit.SECONDS), equalTo(true));

        codeManager.unverify(PLAYER.toUpperCase(Locale.ROOT));
        releaseMail.countDown();
        generation.join(3000);

        assertThat(generation.isAlive(), equalTo(false));
        assertThat(codeManager.hasCode(PLAYER), equalTo(false));
        assertThat(codeManager.checkCodeDetailed(PLAYER, sentCode.get()),
            equalTo(VerificationCodeManager.Result.EXPIRED));
    }

    @Test
    void shouldExpireVerifiedPlayers() {
        VerificationCodeManager codeManager = createCodeManager();
        @SuppressWarnings("unchecked")
        fr.xephi.authme.util.expiring.ExpiringMap<String, Boolean> verifiedPlayers =
            ReflectionTestUtils.getFieldValue(VerificationCodeManager.class, codeManager, "verifiedPlayers");
        // A zero expiration makes the next entry expire immediately without sleeping.
        verifiedPlayers.setExpiration(0, TimeUnit.MILLISECONDS);
        codeManager.verify(PLAYER);
        assertThat(verifiedPlayers.isEmpty(), equalTo(false));

        codeManager.performCleanup();

        assertThat(verifiedPlayers.isEmpty(), equalTo(true));
    }

    private VerificationCodeManager createManagerWithGeneratedCode() {
        given(dataSource.getEmail(PLAYER)).willReturn(DataSourceValueImpl.of(EMAIL));
        given(emailService.sendVerificationMail(eq(PLAYER), eq(EMAIL), anyString())).willReturn(true);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        return createCodeManager();
    }

    private String generateCode(VerificationCodeManager codeManager) {
        codeManager.codeExistOrGenerateNew(PLAYER);
        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationMail(eq(PLAYER), eq(EMAIL), codeCaptor.capture());
        return codeCaptor.getValue();
    }

    private VerificationCodeManager createCodeManager() {
        return new VerificationCodeManager(settings, dataSource, emailService, permissionsManager, bukkitService);
    }
}
