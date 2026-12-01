package fr.xephi.authme.listener;

import fr.xephi.authme.data.TempbanManager;
import fr.xephi.authme.data.captcha.LoginCaptchaManager;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.PreJoinDialogService;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.dialog.DialogResponseView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
class PreJoinLoginProcessorTest {

    @Mock
    private Messages messages;
    @Mock
    private LoginCaptchaManager loginCaptchaManager;
    @Mock
    private TempbanManager tempbanManager;
    @Mock
    private DataSource dataSource;
    @Mock
    private PasswordSecurity passwordSecurity;
    @Mock
    private BukkitService bukkitService;
    @Mock
    private PreJoinDialogService preJoinDialogService;
    @Mock
    private DialogWindowService dialogWindowService;
    @Mock
    private CommonService commonService;

    @Test
    void unresolvedClientAddressSkipsTempbanLookup() {
        PlayerConfigurationConnection connection = mock(PlayerConfigurationConnection.class);
        given(connection.getClientAddress())
            .willReturn(InetSocketAddress.createUnresolved("unresolved.invalid", 25565));
        DialogResponseView view = mock(DialogResponseView.class);
        given(view.getText("password")).willReturn("secret");
        given(loginCaptchaManager.isCaptchaRequired("bobby")).willReturn(false);

        ConcurrentMap<Long, CompletableFuture<String>> pending = new ConcurrentHashMap<>();
        pending.put(1L, new CompletableFuture<>());
        PreJoinLoginProcessor processor = new PreJoinLoginProcessor(messages, loginCaptchaManager, tempbanManager,
            dataSource, passwordSecurity, bukkitService, preJoinDialogService, dialogWindowService,
            commonService, pending);

        processor.processLogin(1L, connection, "Bobby", view);

        verify(tempbanManager, never()).shouldTempban(anyString());
        verify(bukkitService).runTaskAsynchronously(any(Runnable.class));
    }

    @Test
    void doubleClickStartsOnlyOneLogin() {
        PlayerConfigurationConnection connection = mock(PlayerConfigurationConnection.class);
        given(connection.getClientAddress())
            .willReturn(InetSocketAddress.createUnresolved("unresolved.invalid", 25565));
        DialogResponseView view = mock(DialogResponseView.class);
        given(view.getText("password")).willReturn("secret");
        given(loginCaptchaManager.isCaptchaRequired("bobby")).willReturn(false);

        ConcurrentMap<Long, CompletableFuture<String>> pending = new ConcurrentHashMap<>();
        pending.put(1L, new CompletableFuture<>());
        PreJoinLoginProcessor processor = new PreJoinLoginProcessor(messages, loginCaptchaManager, tempbanManager,
            dataSource, passwordSecurity, bukkitService, preJoinDialogService, dialogWindowService,
            commonService, pending);

        processor.processLogin(1L, connection, "Bobby", view);
        processor.processLogin(1L, connection, "Bobby", view);

        verify(bukkitService, times(1)).runTaskAsynchronously(any(Runnable.class));
        verify(dataSource, never()).getAuth(anyString());
    }
}
