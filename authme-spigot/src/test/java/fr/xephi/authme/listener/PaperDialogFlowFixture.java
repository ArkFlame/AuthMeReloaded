package fr.xephi.authme.listener;

import fr.xephi.authme.data.TempbanManager;
import fr.xephi.authme.data.captcha.LoginCaptchaManager;
import fr.xephi.authme.data.captcha.RegistrationCaptchaManager;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.ValidationService;

import static fr.xephi.authme.listener.PaperDialogFlowTestSupport.inlineMock;
import static fr.xephi.authme.listener.PaperDialogFlowTestSupport.setField;

/** Builder for the inline-mocked dependencies shared by the dialog-flow listener tests. */
final class PaperDialogFlowFixture {
    final PaperDialogFlowListener listener = new PaperDialogFlowListener();
    final CommonService commonService = inlineMock(CommonService.class);
    final Messages messages = inlineMock(Messages.class);
    final ValidationService validationService = inlineMock(ValidationService.class);
    final DialogWindowService dialogWindowService = inlineMock(DialogWindowService.class);
    final PreJoinDialogService preJoinDialogService = inlineMock(PreJoinDialogService.class);
    DataSource dataSource;
    PasswordSecurity passwordSecurity;
    LoginCaptchaManager loginCaptchaManager;
    TempbanManager tempbanManager;
    BukkitService bukkitService;
    RegistrationCaptchaManager registrationCaptchaManager;

    private PaperDialogFlowFixture() throws ReflectiveOperationException {
        setField(listener, "commonService", commonService);
        setField(listener, "messages", messages);
        setField(listener, "validationService", validationService);
        setField(listener, "dialogWindowService", dialogWindowService);
        setField(listener, "preJoinDialogService", preJoinDialogService);
    }

    static PaperDialogFlowFixture create() throws ReflectiveOperationException {
        return new PaperDialogFlowFixture();
    }

    PaperDialogFlowFixture withLogin() throws ReflectiveOperationException {
        dataSource = inlineMock(DataSource.class);
        passwordSecurity = inlineMock(PasswordSecurity.class);
        loginCaptchaManager = inlineMock(LoginCaptchaManager.class);
        tempbanManager = inlineMock(TempbanManager.class);
        bukkitService = inlineMock(BukkitService.class);
        setField(listener, "dataSource", dataSource);
        setField(listener, "passwordSecurity", passwordSecurity);
        setField(listener, "loginCaptchaManager", loginCaptchaManager);
        setField(listener, "tempbanManager", tempbanManager);
        setField(listener, "bukkitService", bukkitService);
        return this;
    }

    PaperDialogFlowFixture withRegister() throws ReflectiveOperationException {
        registrationCaptchaManager = inlineMock(RegistrationCaptchaManager.class);
        setField(listener, "registrationCaptchaManager", registrationCaptchaManager);
        return this;
    }
}
