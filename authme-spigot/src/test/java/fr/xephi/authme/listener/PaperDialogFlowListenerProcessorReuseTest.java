package fr.xephi.authme.listener;
import fr.xephi.authme.data.TempbanManager;
import fr.xephi.authme.data.captcha.LoginCaptchaManager;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.platform.PaperDialogActionKeys;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.ValidationService;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.key.Key;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import java.lang.reflect.Field;
import java.util.concurrent.CompletableFuture;
import static fr.xephi.authme.listener.PaperDialogFlowTestSupport.SESSION_ID;
import static fr.xephi.authme.listener.PaperDialogFlowTestSupport.connectionSessions;
import static fr.xephi.authme.listener.PaperDialogFlowTestSupport.mockConnection;
import static fr.xephi.authme.listener.PaperDialogFlowTestSupport.pendingResponses;
import static fr.xephi.authme.listener.PaperDialogFlowTestSupport.setField;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.withSettings;
import static org.mockito.Mockito.verify;
/** Verifies that the dialog click processors are cached and that click routing is unchanged. */
public class PaperDialogFlowListenerProcessorReuseTest {
    @Test
    public void shouldReuseProcessorsAcrossClicksWithoutChangingRouting() throws Exception {
        PaperDialogFlowListener listener = new PaperDialogFlowListener();
        Messages messages = mockInline(Messages.class);
        DataSource dataSource = mockInline(DataSource.class);
        PasswordSecurity passwordSecurity = mockInline(PasswordSecurity.class);
        PreJoinDialogService preJoinDialogService = mockInline(PreJoinDialogService.class);
        LoginCaptchaManager loginCaptchaManager = mockInline(LoginCaptchaManager.class);
        TempbanManager tempbanManager = mockInline(TempbanManager.class);
        BukkitService bukkitService = mockInline(BukkitService.class);
        CommonService commonService = mockInline(CommonService.class);
        ValidationService validationService = mockInline(ValidationService.class);
        DialogWindowService dialogWindowService = mockInline(DialogWindowService.class);
        setField(listener, "messages", messages);
        setField(listener, "dataSource", dataSource);
        setField(listener, "passwordSecurity", passwordSecurity);
        setField(listener, "preJoinDialogService", preJoinDialogService);
        setField(listener, "loginCaptchaManager", loginCaptchaManager);
        setField(listener, "tempbanManager", tempbanManager);
        setField(listener, "bukkitService", bukkitService);
        setField(listener, "commonService", commonService);
        setField(listener, "validationService", validationService);
        setField(listener, "dialogWindowService", dialogWindowService);
        given(messages.retrieveSingle("Bobby", MessageKey.LOGIN_TIMEOUT_ERROR)).willReturn("empty password");
        PlayerConfigurationConnection connection = mockConnection("Bobby");
        connectionSessions(listener).put(connection, SESSION_ID);
        CompletableFuture<String> loginFuture1 = new CompletableFuture<>();
        CompletableFuture<String> registerFuture1 = new CompletableFuture<>();
        pendingResponses(listener, "pendingLoginResponses").put(SESSION_ID, loginFuture1);
        pendingResponses(listener, "pendingRegisterResponses").put(SESSION_ID, registerFuture1);
        // First round builds one processor per action type.
        listener.onPlayerCustomClick(click(connection, PaperDialogActionKeys.PRE_JOIN_LOGIN_SUBMIT, ""));
        listener.onPlayerCustomClick(clickWithoutView(connection, PaperDialogActionKeys.PRE_JOIN_REGISTER_SUBMIT));
        assertThat(loginFuture1.getNow("sentinel"), is("empty password"));
        assertThat(registerFuture1.isDone(), is(true));
        assertThat(registerFuture1.getNow("sentinel"), is((String) null));
        Object loginProcessor = cachedProcessor(listener, "cachedLoginProcessor");
        Object registerProcessor = cachedProcessor(listener, "cachedRegisterProcessor");
        assertNotNull(loginProcessor);
        assertNotNull(registerProcessor);
        // Second round uses the cached instances and still routes to the right handler.
        CompletableFuture<String> loginFuture2 = new CompletableFuture<>();
        CompletableFuture<String> registerFuture2 = new CompletableFuture<>();
        pendingResponses(listener, "pendingLoginResponses").put(SESSION_ID, loginFuture2);
        pendingResponses(listener, "pendingRegisterResponses").put(SESSION_ID, registerFuture2);
        listener.onPlayerCustomClick(click(connection, PaperDialogActionKeys.PRE_JOIN_RECOVERY_SUBMIT,
            "bobby@example.org"));
        listener.onPlayerCustomClick(clickWithoutView(connection, PaperDialogActionKeys.PRE_JOIN_REGISTER_SUBMIT));
        assertSame(loginProcessor, cachedProcessor(listener, "cachedLoginProcessor"));
        assertSame(registerProcessor, cachedProcessor(listener, "cachedRegisterProcessor"));
        assertThat(loginFuture2.getNow("sentinel"), is((String) null));
        assertThat(registerFuture2.getNow("sentinel"), is((String) null));
        verify(preJoinDialogService).storePendingRecoveryEmail(SESSION_ID, "bobby@example.org");
        verify(messages).retrieveSingle("Bobby", MessageKey.LOGIN_TIMEOUT_ERROR);
        verify(preJoinDialogService, never()).storePendingLoginPassword(anyLong(), anyString());
        verify(preJoinDialogService, never()).storePendingPasswordRegistration(anyLong(), anyString(), anyString());
    }
    @Test
    public void shouldNotCreateProcessorsForMalformedOrUnknownDialogIds() throws Exception {
        PaperDialogFlowListener listener = new PaperDialogFlowListener();
        PlayerConfigurationConnection connection = mockConnection("Bobby");
        connectionSessions(listener).put(connection, SESSION_ID);
        CompletableFuture<String> future = new CompletableFuture<>();
        pendingResponses(listener, "pendingLoginResponses").put(SESSION_ID, future);
        listener.onPlayerCustomClick(click(connection, Key.key("authme:does-not-exist"), null));
        listener.onPlayerCustomClick(click(connection, null, null));
        assertNull(cachedProcessor(listener, "cachedLoginProcessor"));
        assertNull(cachedProcessor(listener, "cachedRegisterProcessor"));
        assertThat(future.isDone(), is(false));
    }
    private static PlayerCustomClickEvent click(PlayerConfigurationConnection connection, Key identifier,
                                                String text) {
        PlayerCustomClickEvent event = mockInline(PlayerCustomClickEvent.class);
        given(event.getCommonConnection()).willReturn(connection);
        given(event.getIdentifier()).willReturn(identifier);
        DialogResponseView view = mockInline(DialogResponseView.class);
        given(view.getText(anyString())).willReturn(text);
        given(event.getDialogResponseView()).willReturn(view);
        return event;
    }
    private static PlayerCustomClickEvent clickWithoutView(PlayerConfigurationConnection connection, Key identifier) {
        PlayerCustomClickEvent event = mockInline(PlayerCustomClickEvent.class);
        given(event.getCommonConnection()).willReturn(connection);
        given(event.getIdentifier()).willReturn(identifier);
        given(event.getDialogResponseView()).willReturn(null);
        return event;
    }
    private static <T> T mockInline(Class<T> type) {
        return mock(type, withSettings().mockMaker(MockMakers.INLINE));
    }
    private static Object cachedProcessor(PaperDialogFlowListener listener, String fieldName) throws Exception {
        Field field = PaperDialogFlowListener.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(listener);
    }
}
