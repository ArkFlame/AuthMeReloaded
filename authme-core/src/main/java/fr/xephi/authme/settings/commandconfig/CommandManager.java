package fr.xephi.authme.settings.commandconfig;

import ch.jalu.configme.SettingsManager;
import ch.jalu.configme.SettingsManagerBuilder;
import fr.xephi.authme.initialization.DataFolder;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.GeoIpService;
import fr.xephi.authme.service.yaml.YamlFileResourceProvider;
import fr.xephi.authme.util.FileUtils;
import fr.xephi.authme.util.PlayerUtils;
import fr.xephi.authme.util.lazytags.Tag;
import fr.xephi.authme.util.lazytags.WrappedTagReplacer;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import static fr.xephi.authme.util.lazytags.TagBuilder.createTag;

/**
 * Manages configurable commands to be run when various events occur.
 */
public class CommandManager implements Reloadable {

    private final File dataFolder;
    private final BukkitService bukkitService;
    private final GeoIpService geoIpService;
    private final CommandMigrationService commandMigrationService;
    private final List<Tag<Player>> availableTags = buildAvailableTags();
    private final Set<String> playersWithLoginCommands = ConcurrentHashMap.newKeySet();

    /** Single volatile snapshot so a reload never exposes a mix of old and new command sets. */
    private volatile Replacers replacers;

    @Inject
    CommandManager(@DataFolder File dataFolder, BukkitService bukkitService, GeoIpService geoIpService,
                   CommandMigrationService commandMigrationService) {
        this.dataFolder = dataFolder;
        this.bukkitService = bukkitService;
        this.geoIpService = geoIpService;
        this.commandMigrationService = commandMigrationService;
        reload();
    }

    /**
     * Runs the configured commands for when a player has joined.
     *
     * @param player the joining player
     */
    public void runCommandsOnJoin(Player player) {
        runCommands(player, replacers.onJoin);
    }

    /**
     * Runs the configured commands for when a player has successfully registered.
     *
     * @param player the player who has registered
     */
    public void runCommandsOnRegister(Player player) {
        runCommands(player, replacers.onRegister);
    }

    /**
     * Runs the configured commands for when a player has logged in successfully.
     *
     * @param player the player that logged in
     * @param otherAccounts account names whose IP is the same as the player's
     */
    public void runCommandsOnLogin(Player player, List<String> otherAccounts) {
        if (!playersWithLoginCommands.add(loginKey(player))) {
            return;
        }
        runLoginCommands(player, replacers.onLogin, otherAccounts);
    }

    /**
     * Runs the configured commands for when a player has logged in successfully due to session.
     *
     * @param player the player that logged in
     */
    public void runCommandsOnSessionLogin(Player player) {
        runCommands(player, replacers.onSessionLogin);
    }

    /**
     * @return true if a login or first-login command is configured, i.e. the other-accounts list is consumed
     */
    public boolean hasLoginOrFirstLoginCommands() {
        return !replacers.onLogin.isEmpty() || !replacers.onFirstLogin.isEmpty();
    }

    /**
     * Runs the configured commands for when a player logs in the first time.
     *
     * @param player the player that has logged in for the first time
     * @param otherAccounts account names whose IP is the same as the player's
     */
    public void runCommandsOnFirstLogin(Player player, List<String> otherAccounts) {
        runLoginCommands(player, replacers.onFirstLogin, otherAccounts);
    }

    /**
     * Runs the configured commands for when a player has been unregistered.
     *
     * @param player the player that has been unregistered
     */
    public void runCommandsOnUnregister(Player player) {
        clearLoginStateAndRunCommands(player, replacers.onUnregister);
    }

    /**
     * Runs the configured commands for when a player logs out (by command or by quitting the server).
     *
     * @param player the player that is no longer logged in
     */
    public void runCommandsOnLogout(Player player) {
        clearLoginStateAndRunCommands(player, replacers.onLogout);
    }

    private static String loginKey(Player player) {
        return player.getName().toLowerCase(Locale.ROOT);
    }

    private void runCommands(Player player, WrappedTagReplacer<Command, Player> commands) {
        executeCommands(player, commands.getAdaptedItems(player));
    }

    private <T extends OnLoginCommand> void runLoginCommands(Player player, WrappedTagReplacer<T, Player> commands,
                                                            List<String> otherAccounts) {
        int numberOfOtherAccounts = otherAccounts.size();
        executeCommands(player, commands.getAdaptedItems(player),
            cmd -> shouldCommandBeRun(cmd, numberOfOtherAccounts));
    }

    private void clearLoginStateAndRunCommands(Player player, WrappedTagReplacer<Command, Player> commands) {
        playersWithLoginCommands.remove(loginKey(player));
        runCommands(player, commands);
    }

    private void executeCommands(Player player, List<Command> commands) {
        executeCommands(player, commands, c -> true);
    }

    private <T extends Command> void executeCommands(Player player, List<T> commands, Predicate<T> predicate) {
        for (T cmd : commands) {
            if (predicate.test(cmd)) {
                long delay = cmd.getDelay();
                if (delay > 0) {
                    bukkitService.scheduleSyncDelayedTask(player, () -> dispatchCommand(player, cmd), delay);
                } else {
                    dispatchCommand(player, cmd);
                }
            }
        }
    }

    private void dispatchCommand(Player player, Command command) {
        if (Executor.CONSOLE.equals(command.getExecutor())) {
            bukkitService.dispatchConsoleCommand(command.getCommand());
        } else {
            bukkitService.dispatchCommand(player, command.getCommand());
        }
    }

    private static boolean shouldCommandBeRun(OnLoginCommand command, int numberOfOtherAccounts) {
        return command.getIfNumberOfAccountsAtLeast()
            .map(threshold -> threshold <= numberOfOtherAccounts).orElse(true)
            && command.getIfNumberOfAccountsLessThan()
            .map(threshold -> threshold > numberOfOtherAccounts).orElse(true);
    }

    @Override
    public void reload() {
        File file = new File(dataFolder, "commands.yml");
        FileUtils.copyFileFromResource(file, "commands.yml");

        SettingsManager settingsManager = SettingsManagerBuilder
            .withResource(YamlFileResourceProvider.loadFromFile(file))
            .configurationData(CommandSettingsHolder.class)
            .migrationService(commandMigrationService)
            .create();
        CommandConfig commandConfig = settingsManager.getProperty(CommandSettingsHolder.COMMANDS);
        // Build everything first, then publish in one assignment to keep readers on a consistent set
        replacers = new Replacers(
            newReplacer(commandConfig.getOnJoin(), Command::copyWithCommand),
            newReplacer(commandConfig.getOnLogin(), OnLoginCommand::copyWithCommand),
            newReplacer(commandConfig.getOnFirstLogin(), OnLoginCommand::copyWithCommand),
            newReplacer(commandConfig.getOnSessionLogin(), Command::copyWithCommand),
            newReplacer(commandConfig.getOnRegister(), Command::copyWithCommand),
            newReplacer(commandConfig.getOnUnregister(), Command::copyWithCommand),
            newReplacer(commandConfig.getOnLogout(), Command::copyWithCommand));
    }

    private <T extends Command> WrappedTagReplacer<T, Player> newReplacer(
            Map<String, T> commands, BiFunction<T, String, T> itemCreator) {
        return new WrappedTagReplacer<T, Player>(availableTags, commands.values(), Command::getCommand, itemCreator);
    }

    private List<Tag<Player>> buildAvailableTags() {
        return Arrays.asList(
            createTag("%p",       Player::getName),
            createTag("%nick",    Player::getDisplayName),
            createTag("%ip",      PlayerUtils::getPlayerIp),
            createTag("%country", pl -> geoIpService.getCountryName(PlayerUtils.getPlayerIp(pl))));
    }

    private static final class Replacers {
        private final WrappedTagReplacer<Command, Player> onJoin;
        private final WrappedTagReplacer<OnLoginCommand, Player> onLogin;
        private final WrappedTagReplacer<OnLoginCommand, Player> onFirstLogin;
        private final WrappedTagReplacer<Command, Player> onSessionLogin;
        private final WrappedTagReplacer<Command, Player> onRegister;
        private final WrappedTagReplacer<Command, Player> onUnregister;
        private final WrappedTagReplacer<Command, Player> onLogout;

        private Replacers(WrappedTagReplacer<Command, Player> onJoin,
                          WrappedTagReplacer<OnLoginCommand, Player> onLogin,
                          WrappedTagReplacer<OnLoginCommand, Player> onFirstLogin,
                          WrappedTagReplacer<Command, Player> onSessionLogin,
                          WrappedTagReplacer<Command, Player> onRegister,
                          WrappedTagReplacer<Command, Player> onUnregister,
                          WrappedTagReplacer<Command, Player> onLogout) {
            this.onJoin = onJoin;
            this.onLogin = onLogin;
            this.onFirstLogin = onFirstLogin;
            this.onSessionLogin = onSessionLogin;
            this.onRegister = onRegister;
            this.onUnregister = onUnregister;
            this.onLogout = onLogout;
        }
    }
}
