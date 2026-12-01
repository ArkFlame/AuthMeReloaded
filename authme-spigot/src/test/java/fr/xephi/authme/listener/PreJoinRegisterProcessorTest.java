package fr.xephi.authme.listener;

import fr.xephi.authme.data.captcha.RegistrationCaptchaManager;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.process.register.RegisterSecondaryArgument;
import fr.xephi.authme.process.register.RegistrationType;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.properties.RegistrationSettings;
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

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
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
        PreJoinRegisterProcessor processor = new PreJoinRegisterProcessor(commonService, messages, dataSource,
            validationService, registrationCaptchaManager, preJoinDialogService, dialogWindowService, pending);

        processor.storePendingRegistration(connection, 1L, "Bobby", view);

        verify(dataSource, never()).getAllAuthsByIp(anyString());
        verify(preJoinDialogService).storePendingPasswordRegistration(1L, "validPass", null);
    }
}
