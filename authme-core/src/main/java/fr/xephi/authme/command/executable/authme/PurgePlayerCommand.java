package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.command.ExecutableCommand;
import fr.xephi.authme.command.executable.CommandArguments;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.task.purge.PurgeExecutor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

import javax.inject.Inject;
import java.util.List;
import java.util.Locale;

import static java.util.Collections.singletonList;

/**
 * Command to purge a player.
 */
public class PurgePlayerCommand implements ExecutableCommand {

    @Inject
    private PurgeExecutor purgeExecutor;

    @Inject
    private BukkitService bukkitService;

    @Inject
    private DataSource dataSource;

    @Override
    public void executeCommand(CommandSender sender, List<String> arguments) {
        String name = CommandArguments.getOrNull(arguments, 0);
        if (name == null) {
            sender.sendMessage("Usage: /authme purgeplayer <player> [force]");
            return;
        }
        String lowerName = name.toLowerCase(Locale.ROOT);
        String option = CommandArguments.getOrNull(arguments, 1);
        bukkitService.runTaskAsynchronously(() -> {
            if ("force".equals(option) || !dataSource.isAuthAvailable(lowerName)) {
                OfflinePlayer offlinePlayer = bukkitService.getOfflinePlayer(name);
                purgeExecutor.executePurge(singletonList(offlinePlayer), singletonList(lowerName));
                sender.sendMessage("Purged data for player " + name);
            } else {
                sender.sendMessage("This player is still registered! Are you sure you want to proceed? "
                    + "Use '/authme purgeplayer " + name + " force' to run the command anyway");
            }
        });
    }
}
