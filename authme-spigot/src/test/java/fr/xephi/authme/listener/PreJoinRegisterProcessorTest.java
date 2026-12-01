package fr.xephi.authme.listener;

import fr.xephi.authme.data.captcha.RegistrationCaptchaManager;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.process.register.RegisterSecondaryArgument;
import fr.xephi.authme.process.register.RegistrationType;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.dialog.DialogResponseView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
class PreJoinRegisterProcessorTest {

    @Mock
    private CommonService commonService;
    @Mock
    private Messages messages;
    @Mock
    private DataSource dataSource;
    @Mock
    private ValidationService validationService;
    @Mock
    private RegistrationCaptchaManager registrationCaptchaManager;
    @Mock
    private PreJoinDialogService preJoinDialogService;
    @Mock
    private DialogWindowService dialogWindowService;
    @Mock
    private BukkitService bukkitService;

    @Test
    void unresolvedClientAddressSkipsRegistrationLimitLookup() {
        PlayerConfigurationConnection connection = mock(PlayerConfigurationConnection.class);
        given(connection.getClientAddress())
            .willReturn(InetSocketAddress.createUnresolved("unresolved.invalid", 25565));
        DialogResponseView view = mock(DialogResponseView.class);
        given(view.getText("password")).willReturn("validPass");
        given(commonService.getProperty(RegistrationSettings.REGISTRATION_TYPE)).willReturn(RegistrationType.PASSWORD);
        given(commonService.getProperty(RegistrationSettings.REGISTER_SECOND_ARGUMENT))
            .willReturn(RegisterSecondaryArgument.NONE);
        given(validationService.validatePassword("validPass", "Bobby"))
            .willReturn(new ValidationService.ValidationResult());

        ConcurrentMap<Long, CompletableFuture<String>> pending = new ConcurrentHashMap<>();
        pending.put(1L, new CompletableFuture<>());
        PreJoinRegisterProcessor processor = new PreJoinRegisterProcessor(commonService, messages, dataSource,
            validationService, registrationCaptchaManager, preJoinDialogService, dialogWindowService, bukkitService,
            pending);

        processor.storePendingRegistration(connection, 1L, "Bobby", view);

        verify(dataSource, never()).getAllAuthsByIp(anyString());
        verify(preJoinDialogService).storePendingPasswordRegistration(1L, "validPass", null);
    }

    @Test
    void registrationLimitQueryRunsOffCallerThread() throws InterruptedException {
        PlayerConfigurationConnection connection = mock(PlayerConfigurationConnection.class);
        given(connection.getClientAddress()).willReturn(new InetSocketAddress("10.1.2.3", 25565));
        DialogResponseView view = mock(DialogResponseView.class);
        given(view.getText("password")).willReturn("validPass");
        given(commonService.getProperty(RegistrationSettings.REGISTRATION_TYPE)).willReturn(RegistrationType.PASSWORD);
        given(commonService.getProperty(RegistrationSettings.REGISTER_SECOND_ARGUMENT))
            .willReturn(RegisterSecondaryArgument.NONE);
        given(commonService.getProperty(RestrictionSettings.MAX_REGISTRATION_PER_IP)).willReturn(1);
        given(validationService.validatePassword("validPass", "Bobby"))
            .willReturn(new ValidationService.ValidationResult());

        AtomicReference<Thread> queryThread = new AtomicReference<>();
        given(dataSource.getAllAuthsByIp("10.1.2.3")).willAnswer(invocation -> {
            queryThread.set(Thread.currentThread());
            return List.of();
        });
        doAnswer(invocation -> {
            Runnable task = invocation.getArgument(0);
            Thread worker = new Thread(task);
            worker.start();
            worker.join();
            return null;
        }).when(bukkitService).runTaskAsynchronously(any(Runnable.class));

        ConcurrentMap<Long, CompletableFuture<String>> pending = new ConcurrentHashMap<>();
        pending.put(1L, new CompletableFuture<>());
        PreJoinRegisterProcessor processor = new PreJoinRegisterProcessor(commonService, messages, dataSource,
            validationService, registrationCaptchaManager, preJoinDialogService, dialogWindowService, bukkitService,
            pending);

        processor.storePendingRegistration(connection, 1L, "Bobby", view);

        assertThat(queryThread.get() != null && queryThread.get() != Thread.currentThread(), is(true));
        verify(preJoinDialogService).storePendingPasswordRegistration(1L, "validPass", null);
    }
}
