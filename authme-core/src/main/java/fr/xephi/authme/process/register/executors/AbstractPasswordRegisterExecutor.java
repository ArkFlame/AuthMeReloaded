package fr.xephi.authme.process.register.executors;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.process.SyncProcessManager;
import fr.xephi.authme.process.login.AsynchronousLogin;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import org.bukkit.entity.Player;

import javax.inject.Inject;

import static fr.xephi.authme.process.register.executors.PlayerAuthBuilderHelper.createPlayerAuth;

/**
 * Registration executor for registration methods where the password
 * is supplied by the user.
 *
 * @param <P> the parameters type
 */
abstract class AbstractPasswordRegisterExecutor<P extends AbstractPasswordRegisterParams>
    implements RegistrationExecutor<P> {

    /**
     * Number of ticks to wait before running the login action when it is run synchronously.
     * A small delay is necessary or the database won't return the newly saved PlayerAuth object
     * and the login process thinks the user is not registered.
     */
    private static final int SYNC_LOGIN_DELAY = 5;

    @Inject
    private ValidationService validationService;

    @Inject
    private CommonService commonService;

    @Inject
    private PasswordSecurity passwordSecurity;

    @Inject
    private BukkitService bukkitService;

    @Inject
    private SyncProcessManager syncProcessManager;

    @Inject
    private AsynchronousLogin asynchronousLogin;

    @Override
    public boolean isRegistrationAdmitted(P params) {
        ValidationService.ValidationResult passwordValidation = validationService.validatePassword(
            params.getPassword(), params.getPlayerName());
        if (passwordValidation.hasError()) {
            commonService.send(params.getPlayer(), passwordValidation.getMessageKey(), passwordValidation.getArgs());
            return false;
        }
        return true;
    }

    @Override
    public PlayerAuth buildPlayerAuth(P params) {
        params.setHashedPassword(passwordSecurity.computeHash(params.getPassword(), params.getPlayerName()));
        return createPlayerAuthObject(params);
    }

    /**
     * Creates the PlayerAuth object to store into the database, based on the registration parameters.
     * The default implementation registers the account without an email address; executors which
     * do have an email may override it.
     */
    protected PlayerAuth createPlayerAuthObject(P params) {
        return createPlayerAuth(params, params.getHashedPassword(), null);
    }

    /**
     * Returns whether the player should be automatically logged in after registration.
     */
    protected boolean performLoginAfterRegister(P params) {
        return !commonService.getProperty(RegistrationSettings.FORCE_LOGIN_AFTER_REGISTER);
    }

    /** Logs in the just-registered player, reusing the persisted account when available (no re-read). */
    private void loginAfterPersist(Player player, PlayerAuth persisted) {
        if (persisted != null) {
            asynchronousLogin.forceLogin(player, persisted);
        } else {
            asynchronousLogin.forceLogin(player);
        }
    }

    @Override
    public void executePostPersistAction(P params) {
        Player player = params.getPlayer();
        boolean loginAfterRegister = performLoginAfterRegister(params);
        boolean forceLoginDirectly = loginAfterRegister && commonService.getProperty(PluginSettings.USE_ASYNC_TASKS);
        if (loginAfterRegister && !forceLoginDirectly) {
            // The sync path needs a short delay so the saved account is visible to the login lookup.
            PlayerAuth persisted = params.getPersistedAuth();
            bukkitService.scheduleSyncDelayedTask(player, () -> loginAfterPersist(player, persisted), SYNC_LOGIN_DELAY);
        }
        syncProcessManager.processSyncPasswordRegister(player);
        if (forceLoginDirectly) {
            // Already on a worker thread: log in directly, after the sync continuation to preserve order.
            loginAfterPersist(player, params.getPersistedAuth());
        }
    }
}
