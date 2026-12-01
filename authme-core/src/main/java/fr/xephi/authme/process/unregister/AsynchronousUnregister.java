package fr.xephi.authme.process.unregister;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.events.UnregisterByAdminEvent;
import fr.xephi.authme.events.UnregisterByPlayerEvent;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.process.AsynchronousProcess;
import fr.xephi.authme.process.logout.LogoutActions;
import fr.xephi.authme.proxy.ProxyMessageType;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.TeleportationService;
import fr.xephi.authme.service.bungeecord.BungeeSender;
import fr.xephi.authme.settings.commandconfig.CommandManager;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import javax.inject.Inject;

public class AsynchronousUnregister implements AsynchronousProcess {
    
    private final ConsoleLogger logger = ConsoleLoggerFactory.get(AsynchronousUnregister.class);

    @Inject
    private DataSource dataSource;

    @Inject
    private CommonService service;

    @Inject
    private PasswordSecurity passwordSecurity;

    @Inject
    private PlayerCache playerCache;

    @Inject
    private BukkitService bukkitService;

    @Inject
    private LimboService limboService;

    @Inject
    private TeleportationService teleportationService;

    @Inject
    private CommandManager commandManager;

    @Inject
    private BungeeSender bungeeSender;

    /**
     * Processes a player's request to unregister himself. Unregisters the player after
     * successful password check.
     *
     * @param player the player
     * @param password the input password to check before unregister
     */
    public void unregister(Player player, String password) {
        String name = player.getName();
        PlayerAuth cachedAuth = playerCache.getAuth(name);
        if (cachedAuth == null) return;
        if (!passwordSecurity.comparePassword(password, cachedAuth.getPassword(), name)) {
            service.send(player, MessageKey.WRONG_PASSWORD);
        } else if (!dataSource.removeAuth(name)) {
            service.send(player, MessageKey.ERROR);
        } else {
            performPostUnregisterActions(name, player);
            logger.info(name + " unregistered himself");
            try {
                bukkitService.createAndCallEvent(isAsync -> new UnregisterByPlayerEvent(player, isAsync));
            } catch (RuntimeException e) {
                // The account is already removed; a throwing listener must not abort the task.
                logger.logException("Error while calling UnregisterByPlayerEvent for '" + name + "':", e);
            }
        }
    }

    /**
     * Unregisters a player as administrator or console.
     *
     * @param initiator the initiator of this process (nullable)
     * @param name the name of the player
     * @param player the according Player object (nullable)
     */
    // We need to have the name and the player separate because Player might be null in this case:
    // we might have some player in the database that has never been online on the server
    public void adminUnregister(CommandSender initiator, String name, Player player) {
        if (dataSource.removeAuth(name)) {
            performPostUnregisterActions(name, player);
            bukkitService.createAndCallEvent(isAsync -> new UnregisterByAdminEvent(player, name, isAsync, initiator));
            logger.info(name + " was unregistered" + (initiator == null ? "" : " by " + initiator.getName()));
            if (initiator != null) {
                service.send(initiator, MessageKey.UNREGISTERED_SUCCESS);
            }
        } else if (initiator != null) {
            service.send(initiator, MessageKey.ERROR);
        }
    }

    /**
     * Process the post unregister actions. Makes the user status consistent.
     *
     * @param name the name of the player
     * @param player the according Player object (nullable)
     */
    private void performPostUnregisterActions(String name, Player player) {
        boolean sendBungeeLogout = player != null && playerCache.isAuthenticated(name);
        playerCache.removePlayer(name);

        if (player == null || !player.isOnline()) {
            if (sendBungeeLogout) {
                bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player,
                    () -> bungeeSender.sendAuthMeBungeecordMessage(player, ProxyMessageType.LOGOUT));
            }
            return;
        }

        boolean force = service.getProperty(RegistrationSettings.FORCE);

        // Run all player-facing actions in a single hop on the player's thread
        bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () -> {
            if (sendBungeeLogout) {
                bungeeSender.sendAuthMeBungeecordMessage(player, ProxyMessageType.LOGOUT);
            }
            if (force) {
                teleportationService.teleportOnJoin(player);
            }
            commandManager.runCommandsOnUnregister(player);
            if (force) {
                limboService.createLimboPlayer(player, false);
                LogoutActions.applyBlindEffect(player, service, bukkitService, RestrictionSettings.REGISTER_TIMEOUT);
            }
        });

        service.send(player, MessageKey.UNREGISTERED_SUCCESS);
    }

}
