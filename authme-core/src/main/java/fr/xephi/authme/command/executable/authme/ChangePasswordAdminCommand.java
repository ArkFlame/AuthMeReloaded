package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.command.executable.CommandArguments;
import fr.xephi.authme.command.executable.CommandValidation;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.process.Management;
import fr.xephi.authme.service.ValidationService;
import org.bukkit.command.CommandSender;

import javax.inject.Inject;
import java.util.List;

/**
 * Admin command for changing a player's password.
 */
public class ChangePasswordAdminCommand extends AbstractPlayerAuthCommand {

    @Inject
    private ValidationService validationService;

    @Inject
    private Management management;

    @Override
    public void executeCommand(CommandSender sender, List<String> arguments) {
        String playerName = CommandArguments.getOrNull(arguments, 0);
        String password = CommandArguments.getOrNull(arguments, 1);
        if (playerName == null || password == null) {
            getCommonService().send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
            return;
        }
        if (CommandValidation.isValid(getCommonService(), sender,
            validationService.validatePassword(password, playerName))) {
            management.performPasswordChangeAsAdmin(sender, playerName, password);
        }
    }
}
