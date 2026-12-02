package fr.xephi.authme.process;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.data.TempbanManager;
import fr.xephi.authme.data.VerificationCodeManager;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.captcha.LoginCaptchaManager;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.platform.DialogAdapter;
import fr.xephi.authme.mail.EmailService;
import fr.xephi.authme.process.join.AsynchronousJoin;
import fr.xephi.authme.process.login.AsynchronousLogin;
import fr.xephi.authme.process.quit.AsynchronousQuit;
import fr.xephi.authme.process.register.AsyncRegister;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogStateService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.FloodgateService;
import fr.xephi.authme.service.PasswordRecoveryService;
import fr.xephi.authme.service.PendingPremiumCache;
import fr.xephi.authme.service.PluginHookService;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.PremiumLoginVerifier;
import fr.xephi.authme.service.PremiumService;
import fr.xephi.authme.service.ProxyLoginRequestValidator;
import fr.xephi.authme.service.RecoveryCodeService;
import fr.xephi.authme.service.SessionService;
import fr.xephi.authme.service.TeleportationService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.service.bungeecord.BungeeSender;
import fr.xephi.authme.settings.SpawnLoader;
import fr.xephi.authme.settings.WelcomeMessageConfiguration;
import fr.xephi.authme.settings.commandconfig.CommandManager;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import fr.xephi.authme.settings.properties.EmailSettings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.PremiumSettings;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import ch.jalu.configme.properties.Property;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.mockito.stubbing.Answer;

import java.lang.reflect.Field;
import java.util.UUID;
import java.util.stream.Collectors;

import static fr.xephi.authme.process.ProcessTestFixtures.mockOnlinePlayer;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static fr.xephi.authme.listener.TestPlayerUtils.mockInline;

/**
 * Pins the DataSource and scheduler call counts on the auth hot path (password login, forceLogin,
 * forceLogin with a persisted account). Counts are read from the Mockito invocation log, filtered by
 * method name, so a failure names the exact calls. The expected values are best expectations from code
 * reading and have not been run yet: the first Maven run decides and must be used to correct them.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HotPathCountsTest {

    private static final String IP = "127.0.0.1";
    /** Version 4 UUID, so the premium bypass compares it directly (no v3 session verification). */
    private static final UUID PREMIUM_UUID = UUID.fromString("123e4567-e89b-42d3-a456-426614174000");

    @InjectMocks
    @Spy
    private AsynchronousLogin asynchronousLogin;

    @Mock private DataSource dataSource;
    @Mock private PlayerCache playerCache;
    @Mock private CommonService commonService;
    @Mock private LimboService limboService;
    @Mock private BukkitService bukkitService;
    @Mock private PasswordSecurity passwordSecurity;
    @Mock private LoginCaptchaManager loginCaptchaManager;
    @Mock private TempbanManager tempbanManager;
    @Mock private SessionService sessionService;
    @Mock private BungeeSender bungeeSender;
    @Mock private DialogAdapter dialogAdapter;
    @Mock private DialogStateService dialogStateService;
    @Mock private DialogWindowService dialogWindowService;
    @Mock private SyncProcessManager syncProcessManager;
    @Mock private CommandManager commandManager;
    @Mock private ValidationService validationService;
    @Mock private ProxySessionManager proxySessionManager;
    @Mock private PremiumLoginVerifier premiumLoginVerifier;
    @Mock private PasswordRecoveryService passwordRecoveryService;
    @Mock private PluginHookService pluginHookService;
    @Mock private PreJoinDialogService preJoinDialogService;
    @Mock private WelcomeMessageConfiguration welcomeMessageConfiguration;
    @Mock private PendingPremiumCache pendingPremiumCache;
    @Mock private PremiumService premiumService;
    @Mock private FloodgateService floodgateService;
    @Mock private ProxyLoginRequestValidator proxyLoginRequestValidator;
    @Mock private EmailService emailService;
    @Mock private RecoveryCodeService recoveryCodeService;
    @Mock private AsyncRegister asyncRegister;
    /** Inline mock (set in wireJoinAndQuit): AuthMe.isEnabled() is final, so a plain mock cannot stub it. */
    private AuthMe plugin;
    @Mock private SpawnLoader spawnLoader;
    @Mock private VerificationCodeManager codeManager;
    @Mock private TeleportationService teleportationService;

    @InjectMocks
    private AsynchronousJoin asynchronousJoin;

    @InjectMocks
    private AsynchronousQuit asynchronousQuit;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    /** Unstubbed settings return their configured default, so Boolean/String reads never see null. */
    @BeforeEach
    void useDefaultSettings() {
        doAnswer(invocation -> ((Property<?>) invocation.getArgument(0)).getDefaultValue())
            .when(commonService).getProperty(any());
    }

    /**
     * Wires what @InjectMocks cannot: the join must call the same AsynchronousLogin spy the login tests use
     * (a @Spy that is itself @InjectMocks is not a reliable injection candidate), and quit needs an inline AuthMe.
     */
    @BeforeEach
    void wireJoinAndQuit() throws ReflectiveOperationException {
        plugin = mockInline(AuthMe.class);
        setField(asynchronousJoin, "asynchronousLogin", asynchronousLogin);
        setField(asynchronousQuit, "plugin", plugin);
    }

    private static void setField(Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    void passwordLoginReadsAccountOnceAndSkipsOtherAccountsByDefault() {
        // given
        Player player = mockOnlinePlayer("hotpathpw", IP);
        given(dataSource.getAuth("hotpathpw")).willReturn(registeredAuth("hotpathpw"));
        given(passwordSecurity.comparePassword(any(), any(), any())).willReturn(true);
        stubDefaultSettings();

        // when
        asynchronousLogin.login(player, "password");

        // then
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAuth"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAllAuthsByIp"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "updateSession"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "setLogged"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), schedulerHops(bukkitService), equalTo(0L));
    }

    @Test
    void passwordLoginReadsOtherAccountsWhenDisplayed() {
        // given
        Player player = mockOnlinePlayer("hotpathdisp", IP);
        given(dataSource.getAuth("hotpathdisp")).willReturn(registeredAuth("hotpathdisp"));
        given(passwordSecurity.comparePassword(any(), any(), any())).willReturn(true);
        stubDefaultSettings();
        given(commonService.getProperty(RestrictionSettings.DISPLAY_OTHER_ACCOUNTS)).willReturn(true);

        // when
        asynchronousLogin.login(player, "password");

        // then
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAllAuthsByIp"), equalTo(1L));
    }

    @Test
    void forceLoginWithoutKnownAuthReadsAccountOnce() {
        // given
        Player player = mockOnlinePlayer("hotpathforce", IP);
        given(dataSource.getAuth("hotpathforce")).willReturn(registeredAuth("hotpathforce"));
        stubDefaultSettings();

        // when
        asynchronousLogin.forceLogin(player);

        // then
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAuth"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAllAuthsByIp"), equalTo(0L));
    }

    /** forceLogin after register: the executor passes the persisted account, so the login must not re-read it. */
    @Test
    void forceLoginAfterRegisterUsesPersistedAuthWithoutReread() {
        // given
        Player player = mockOnlinePlayer("hotpathreg", IP);
        PlayerAuth persisted = registeredAuth("hotpathreg");
        stubDefaultSettings();

        // when
        asynchronousLogin.forceLogin(player, persisted);

        // then
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAuth"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAllAuthsByIp"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "updateSession"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "setLogged"), equalTo(1L));
    }

    /** Join of a registered player who has a valid session: the session branch resumes, then forceLogin runs. */
    @Test
    void joinWithSessionReadsAccountOnceAndResumesOnce() {
        // given
        Player player = mockJoiningPlayer("hotpathsess");
        given(dataSource.getAuth("hotpathsess")).willReturn(registeredAuth("hotpathsess"));
        given(sessionService.canResumeSession(player)).willReturn(true);
        stubJoinSettings();
        runScheduledTasksInline();

        // when
        asynchronousJoin.processJoin(player);

        // then
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAuth"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAllAuthsByIp"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "updateSession"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "setLogged"), equalTo(1L));
        // resumeSession: scheduleSync (commands on session login) + runTaskOptionallyAsync (forceLogin)
        assertThat(report(dataSource, bukkitService), schedulerHops(bukkitService), equalTo(2L));
        verify(asynchronousLogin).forceLogin(eq(player), any(PlayerAuth.class));
    }

    /** Join of a registered premium player whose UUID is verified (v4): premium bypass, then forceLogin. */
    @Test
    void joinWithVerifiedPremiumReadsAccountOnceAndLogsIn() {
        // given
        Player player = mockJoiningPlayer("hotpathprem");
        PlayerAuth premiumAuth = PlayerAuth.builder().name("hotpathprem").premiumUuid(PREMIUM_UUID).build();
        given(dataSource.getAuth("hotpathprem")).willReturn(premiumAuth);
        stubJoinSettings();
        given(commonService.getProperty(PremiumSettings.ENABLE_PREMIUM)).willReturn(true);
        runScheduledTasksInline();

        // when
        asynchronousJoin.processJoin(player);

        // then
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAuth"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAllAuthsByIp"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "updateSession"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "setLogged"), equalTo(1L));
        // forceLoginAsync: one runTaskOptionallyAsync
        assertThat(report(dataSource, bukkitService), schedulerHops(bukkitService), equalTo(1L));
        verify(asynchronousLogin).forceLogin(eq(player), any(PlayerAuth.class));
    }

    /** Join of a registered player with no bypass: the player is put in limbo and must log in. */
    @Test
    void joinMustLogInReadsAccountOnceAndNeverLogsIn() {
        // given
        Player player = mockJoiningPlayer("hotpathlogin");
        given(dataSource.getAuth("hotpathlogin")).willReturn(registeredAuth("hotpathlogin"));
        stubJoinSettings();
        runScheduledTasksInline();

        // when
        asynchronousJoin.processJoin(player);

        // then
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAuth"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAllAuthsByIp"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "updateSession"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "setLogged"), equalTo(0L));
        // processJoinSync: one scheduleSync that creates the limbo player
        assertThat(report(dataSource, bukkitService), schedulerHops(bukkitService), equalTo(1L));
    }

    /** Quit of a logged-in player with sessions disabled: one batched write, then the cache is dropped. */
    @Test
    void quitOfLoggedInPlayerWritesOnceWithoutSessions() {
        // given
        Player player = mockOnlinePlayer("hotpathquit", IP);
        given(playerCache.getAuth("hotpathquit")).willReturn(registeredAuth("hotpathquit"));
        given(plugin.isEnabled()).willReturn(true);
        stubQuitSettings(false);

        // when
        asynchronousQuit.processQuit(player);

        // then
        assertThat(report(dataSource, bukkitService), count(dataSource, "getAuth"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "updateOnQuit"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "updateSession"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "setUnlogged"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "invalidateCache"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(syncProcessManager, "processSyncPlayerQuit"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), schedulerHops(bukkitService), equalTo(0L));
    }

    /** Quit of a logged-in player with sessions enabled: the session is kept and the flag is cleared separately. */
    @Test
    void quitOfLoggedInPlayerWithSessionsKeepsSessionAndUnsetsFlag() {
        // given
        Player player = mockOnlinePlayer("hotpathqsess", IP);
        given(playerCache.getAuth("hotpathqsess")).willReturn(registeredAuth("hotpathqsess"));
        given(plugin.isEnabled()).willReturn(true);
        stubQuitSettings(true);

        // when
        asynchronousQuit.processQuit(player);

        // then
        assertThat(report(dataSource, bukkitService), count(dataSource, "updateOnQuit"), equalTo(0L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "updateSession"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "setUnlogged"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), count(dataSource, "invalidateCache"), equalTo(1L));
        assertThat(report(dataSource, bukkitService), schedulerHops(bukkitService), equalTo(0L));
    }

    /** Player mock for the join tests: online, with the Mojang v4 UUID that the premium tests compare against. */
    private Player mockJoiningPlayer(String name) {
        Player player = mockOnlinePlayer(name, IP);
        given(player.getUniqueId()).willReturn(PREMIUM_UUID);
        return player;
    }

    /** Stubs what the join needs to reach the login branches. Unstubbed booleans keep their defaults. */
    private void stubJoinSettings() {
        stubDefaultSettings();
        given(validationService.fulfillsNameRestrictions(any())).willReturn(true);
        given(preJoinDialogService.consumeSession(any())).willReturn(PreJoinDialogService.PendingDialogState.NONE);
        // Default is true, which would call createAndCallEvent (null in this mock fixture).
        given(commonService.getProperty(RestrictionSettings.PROTECT_INVENTORY_BEFORE_LOGIN)).willReturn(false);
        // Post-join dialog would add a runTaskLater hop; keep it out so the count is the join's own.
        given(commonService.getProperty(RegistrationSettings.USE_DIALOG_UI)).willReturn(false);
    }

    private void stubQuitSettings(boolean sessionsEnabled) {
        given(commonService.getProperty(PluginSettings.SESSIONS_ENABLED)).willReturn(sessionsEnabled);
        given(commonService.getProperty(RestrictionSettings.SAVE_QUIT_LOCATION)).willReturn(false);
    }

    /**
     * Runs the Runnable passed to the scheduler inline, so the continuation's DataSource calls are recorded
     * too. The hop itself is still recorded by the BukkitService mock.
     */
    private void runScheduledTasksInline() {
        doAnswer(runLastArgument()).when(bukkitService).runTaskOptionallyAsync(any());
        doAnswer(runLastArgument()).when(bukkitService).scheduleSyncTaskFromOptionallyAsyncTask(any(), any());
    }

    private static Answer<Object> runLastArgument() {
        return invocation -> {
            Object[] args = invocation.getArguments();
            ((Runnable) args[args.length - 1]).run();
            return null;
        };
    }

    private void stubDefaultSettings() {
        given(commonService.getProperty(DatabaseSettings.MYSQL_COL_GROUP)).willReturn("");
        given(commonService.getProperty(RestrictionSettings.DISPLAY_OTHER_ACCOUNTS)).willReturn(false);
        given(commonService.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(false);
    }

    private static PlayerAuth registeredAuth(String name) {
        return PlayerAuth.builder().name(name).build();
    }

    /** Number of recorded invocations on the mock whose method has the given name. */
    private static long count(Object mock, String methodName) {
        return mockingDetails(mock).getInvocations().stream()
            .filter(i -> i.getMethod().getName().equals(methodName))
            .count();
    }

    /** Full recorded call list, attached to every assertion so a failure prints the real counts. */
    private static String report(DataSource dataSource, BukkitService bukkitService) {
        return "dataSource calls=" + mockingDetails(dataSource).getInvocations().stream()
            .map(i -> i.getMethod().getName()).collect(Collectors.toList())
            + " bukkit calls=" + mockingDetails(bukkitService).getInvocations().stream()
            .map(i -> i.getMethod().getName()).collect(Collectors.toList());
    }

    /** Scheduler hops: BukkitService calls that defer work to a task or a region. */
    private static long schedulerHops(Object mock) {
        return mockingDetails(mock).getInvocations().stream()
            .map(i -> i.getMethod().getName())
            .filter(n -> n.startsWith("runTask") || n.startsWith("scheduleSync") || n.startsWith("runOn"))
            .count();
    }
}
