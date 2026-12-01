package fr.xephi.authme.listener;

import fr.xephi.authme.data.captcha.RegistrationCaptchaManager;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.platform.DialogWindowSpec;
import fr.xephi.authme.platform.PaperDialogHelper;
import fr.xephi.authme.process.register.RegisterSecondaryArgument;
import fr.xephi.authme.process.register.RegistrationType;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.DialogWindowService;
import fr.xephi.authme.service.PreJoinDialogService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import fr.xephi.authme.util.InternetProtocolUtils;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.dialog.DialogResponseView;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentMap;

/**
 * Validates the answer submitted through a pre-join registration dialog and stores it for the join phase.
 */
final class PreJoinRegisterProcessor {

    private final CommonService commonService;
    private final Messages messages;
    private final DataSource dataSource;
    private final ValidationService validationService;
    private final RegistrationCaptchaManager registrationCaptchaManager;
    private final PreJoinDialogService preJoinDialogService;
    private final DialogWindowService dialogWindowService;
    private final BukkitService bukkitService;
    private final ConcurrentMap<Long, CompletableFuture<String>> pendingResponses;

    PreJoinRegisterProcessor(CommonService commonService, Messages messages, DataSource dataSource,
                             ValidationService validationService,
                             RegistrationCaptchaManager registrationCaptchaManager,
                             PreJoinDialogService preJoinDialogService, DialogWindowService dialogWindowService,
                             BukkitService bukkitService,
                             ConcurrentMap<Long, CompletableFuture<String>> pendingResponses) {
        this.commonService = commonService;
        this.messages = messages;
        this.dataSource = dataSource;
        this.validationService = validationService;
        this.registrationCaptchaManager = registrationCaptchaManager;
        this.preJoinDialogService = preJoinDialogService;
        this.dialogWindowService = dialogWindowService;
        this.bukkitService = bukkitService;
        this.pendingResponses = pendingResponses;
    }

    void storePendingRegistration(PlayerConfigurationConnection connection, long sessionId, String playerName,
                                  DialogResponseView dialogResponseView) {
        if (dialogResponseView == null) {
            PaperDialogSessionSupport.completeResponse(pendingResponses, sessionId, null);
            return;
        }

        // Read the registration settings once per submission; error paths reuse this snapshot.
        RegistrationType registrationType = commonService.getProperty(RegistrationSettings.REGISTRATION_TYPE);
        RegisterSecondaryArgument secondArg = commonService.getProperty(RegistrationSettings.REGISTER_SECOND_ARGUMENT);

        // Registration through the dialog must not bypass the registration captcha requirement
        if (registrationCaptchaManager != null && registrationCaptchaManager.isCaptchaRequired(playerName)) {
            String code = registrationCaptchaManager.getCaptchaCodeOrGenerateNew(playerName);
            showError(connection, playerName, registrationType, secondArg,
                MessageKey.CAPTCHA_FOR_REGISTRATION_REQUIRED, code);
            return;
        }

        Runnable storeRegistration = () -> storeValidatedRegistration(connection, sessionId, playerName,
            registrationType, secondArg, dialogResponseView);
        if (!exceedsRegistrationLimit(connection, playerName, sessionId, storeRegistration)) {
            storeRegistration.run();
        }
    }

    private void storeValidatedRegistration(PlayerConfigurationConnection connection, long sessionId,
                                            String playerName, RegistrationType registrationType,
                                            RegisterSecondaryArgument secondArg, DialogResponseView dialogResponseView) {
        if (registrationType == RegistrationType.EMAIL) {
            storeEmailRegistration(connection, sessionId, playerName, registrationType, secondArg, dialogResponseView);
        } else {
            storePasswordRegistration(connection, sessionId, playerName, registrationType, secondArg, dialogResponseView);
        }
    }

    /**
     * Runs the per-IP account query off the configuration thread. Returns {@code true} when the
     * query was dispatched asynchronously; the continuation then either reports the limit or stores
     * the registration once the count is known.
     */
    private boolean exceedsRegistrationLimit(PlayerConfigurationConnection connection, String playerName,
                                             long sessionId, Runnable onAllowed) {
        InetSocketAddress clientAddress = connection.getClientAddress();
        InetAddress address = clientAddress == null ? null : clientAddress.getAddress();
        if (address == null) {
            return false;
        }
        String ip = address.getHostAddress();
        int maxRegPerIp = commonService.getProperty(RestrictionSettings.MAX_REGISTRATION_PER_IP);
        if (maxRegPerIp <= 0 || InternetProtocolUtils.isLoopbackAddress(ip)) {
            return false;
        }
        bukkitService.runTaskAsynchronously(() -> {
            List<String> otherAccounts = dataSource.getAllAuthsByIp(ip);
            if (otherAccounts.size() < maxRegPerIp) {
                onAllowed.run();
                return;
            }
            PaperDialogSessionSupport.completeResponse(pendingResponses, sessionId,
                messages.retrieveSingle(playerName, MessageKey.MAX_REGISTER_EXCEEDED,
                    Integer.toString(maxRegPerIp), Integer.toString(otherAccounts.size()),
                    String.join(", ", otherAccounts)));
        });
        return true;
    }

    private void storeEmailRegistration(PlayerConfigurationConnection connection, long sessionId, String playerName,
                                        RegistrationType registrationType, RegisterSecondaryArgument secondArg,
                                        DialogResponseView view) {
        String email = view.getText("email");
        if (email == null || email.isBlank() || !validationService.validateEmail(email)) {
            showError(connection, playerName, registrationType, secondArg, MessageKey.INVALID_EMAIL);
            return;
        }
        if (secondArg == RegisterSecondaryArgument.CONFIRMATION && !email.equals(view.getText("confirm"))) {
            showError(connection, playerName, registrationType, secondArg, MessageKey.PASSWORD_MATCH_ERROR);
            return;
        }
        preJoinDialogService.storePendingEmailRegistration(sessionId, email);
        PaperDialogSessionSupport.completeResponse(pendingResponses, sessionId, null);
    }

    private void storePasswordRegistration(PlayerConfigurationConnection connection, long sessionId,
                                           String playerName, RegistrationType registrationType,
                                           RegisterSecondaryArgument secondArg, DialogResponseView view) {
        String password = view.getText("password");
        if (password == null || password.isBlank()) {
            showError(connection, playerName, registrationType, secondArg, MessageKey.INVALID_PASSWORD_LENGTH);
            return;
        }
        if (secondArg == RegisterSecondaryArgument.CONFIRMATION && !password.equals(view.getText("confirm"))) {
            showError(connection, playerName, registrationType, secondArg, MessageKey.PASSWORD_MATCH_ERROR);
            return;
        }
        ValidationService.ValidationResult passwordResult = validationService.validatePassword(password, playerName);
        if (passwordResult.hasError()) {
            showError(connection, playerName, registrationType, secondArg,
                passwordResult.getMessageKey(), passwordResult.getArgs());
            return;
        }
        String email = null;
        if (secondArg == RegisterSecondaryArgument.EMAIL_MANDATORY
            || secondArg == RegisterSecondaryArgument.EMAIL_OPTIONAL) {
            email = view.getText("email");
            if ((email == null || email.isBlank())
                ? secondArg == RegisterSecondaryArgument.EMAIL_MANDATORY
                : !validationService.validateEmail(email)) {
                showError(connection, playerName, registrationType, secondArg, MessageKey.INVALID_EMAIL);
                return;
            }
        }
        preJoinDialogService.storePendingPasswordRegistration(sessionId, password, email);
        PaperDialogSessionSupport.completeResponse(pendingResponses, sessionId, null);
    }

    private void showError(PlayerConfigurationConnection connection, String playerName,
                           RegistrationType registrationType, RegisterSecondaryArgument secondArg,
                           MessageKey key, String... args) {
        String errorMessage = messages.retrieveSingle(playerName, key, args);
        DialogWindowSpec spec = dialogWindowService.createPreJoinRegisterDialog(playerName, registrationType, secondArg);
        connection.getAudience().showDialog(PaperDialogHelper.createPreJoinRegisterDialog(spec.withBody(errorMessage)));
    }
}
