package fr.xephi.authme.command.executable.authme;

import com.google.common.primitives.Ints;
import fr.xephi.authme.command.ExecutableCommand;
import fr.xephi.authme.command.executable.CommandArguments;
import fr.xephi.authme.task.purge.PurgeService;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

import javax.inject.Inject;
import java.util.Calendar;
import java.util.List;

/**
 * Command for purging the data of players which have not been online for a given number
 * of days. Depending on the settings, this removes player data in third-party plugins as well.
 */
public class PurgeCommand implements ExecutableCommand {

    private static final int MINIMUM_LAST_SEEN_DAYS = 30;

    @Inject
    private PurgeService purgeService;

    @Override
    public void executeCommand(CommandSender sender, List<String> arguments) {
        String value = CommandArguments.getOrNull(arguments, 0);
        Integer days = value == null ? null : Ints.tryParse(value);
        if (days == null) {
            sender.sendMessage(ChatColor.RED + "The value you've entered is invalid!");
            return;
        }
        if (days < MINIMUM_LAST_SEEN_DAYS) {
            sender.sendMessage(ChatColor.RED + "You can only purge data older than "
                + MINIMUM_LAST_SEEN_DAYS + " days");
            return;
        }

        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DATE, -days);
        purgeService.runPurge(sender, calendar.getTimeInMillis());
    }
}
