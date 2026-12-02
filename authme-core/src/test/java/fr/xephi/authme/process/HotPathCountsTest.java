package fr.xephi.authme.process;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.TempbanManager;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.captcha.LoginCaptchaManager;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.platform.DialogAdapter;
import fr.xephi.authme.process.login.AsynchronousLogin;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogStateService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.SessionService;
import fr.xephi.authme.service.bungeecord.BungeeSender;
import fr.xephi.authme.settings.commandconfig.CommandManager;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import fr.xephi.authme.settings.properties.EmailSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static fr.xephi.authme.process.ProcessTestFixtures.mockOnlinePlayer;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mockingDetails;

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

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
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
        assertThat(count(dataSource, "getAuth"), equalTo(1L));
        assertThat(count(dataSource, "getAllAuthsByIp"), equalTo(0L));
        assertThat(count(dataSource, "updateSession"), equalTo(1L));
        assertThat(count(dataSource, "setLogged"), equalTo(1L));
        assertThat(schedulerHops(bukkitService), equalTo(0L));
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
        assertThat(count(dataSource, "getAllAuthsByIp"), equalTo(1L));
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
        assertThat(count(dataSource, "getAuth"), equalTo(1L));
        assertThat(count(dataSource, "getAllAuthsByIp"), equalTo(0L));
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
        assertThat(count(dataSource, "getAuth"), equalTo(0L));
        assertThat(count(dataSource, "getAllAuthsByIp"), equalTo(0L));
        assertThat(count(dataSource, "updateSession"), equalTo(1L));
        assertThat(count(dataSource, "setLogged"), equalTo(1L));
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

    /** Scheduler hops: BukkitService calls that defer work to a task or a region. */
    private static long schedulerHops(Object mock) {
        return mockingDetails(mock).getInvocations().stream()
            .map(i -> i.getMethod().getName())
            .filter(n -> n.startsWith("runTask") || n.startsWith("scheduleSync") || n.startsWith("runOn"))
            .count();
    }
}
