package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.command.CommandDescription;
import fr.xephi.authme.command.CommandInitializer;
import fr.xephi.authme.command.CommandMapper;
import fr.xephi.authme.command.ExecutableCommand;
import fr.xephi.authme.command.FoundCommandResult;
import fr.xephi.authme.command.help.HelpProvider;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.service.AntiBotService;
import org.bukkit.command.CommandSender;

import javax.inject.Inject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Display or change the status of the antibot mod.
 */
public class SwitchAntiBotCommand implements ExecutableCommand {

    @Inject
    private AntiBotService antiBotService;

    @Inject
    private CommandMapper commandMapper;

    @Inject
    private HelpProvider helpProvider;

    @Inject
    private Messages messages;

    @Inject
    private CommandInitializer commandInitializer;

    @Override
    public void executeCommand(final CommandSender sender, List<String> arguments) {
        if (arguments.isEmpty()) {
            messages.send(sender, MessageKey.ANTIBOT_STATUS, antiBotService.getAntiBotStatus().name());
            return;
        }

        String newState = arguments.get(0);

        boolean enabled = "ON".equalsIgnoreCase(newState);
        if (enabled || "OFF".equalsIgnoreCase(newState)) {
            antiBotService.overrideAntiBotStatus(enabled);
            messages.send(sender, enabled
                ? MessageKey.ANTIBOT_OVERRIDE_ENABLED
                : MessageKey.ANTIBOT_OVERRIDE_DISABLED);
        } else {
            messages.send(sender, MessageKey.ANTIBOT_INVALID_MODE);
            List<String> path = resolveCommandPath();
            FoundCommandResult result = commandMapper.mapPartsToCommand(sender, path);
            helpProvider.outputHelp(sender, result, HelpProvider.SHOW_ARGUMENTS);
            messages.send(sender, MessageKey.COMMAND_DETAILED_HELP,
                path.get(0) + " help " + path.get(1));
        }
    }

    /** Resolves the registered base and child labels instead of hardcoding the command path. */
    private List<String> resolveCommandPath() {
        for (CommandDescription base : commandInitializer.getCommands()) {
            for (CommandDescription child : base.getChildren()) {
                if (child.getExecutableCommand() == SwitchAntiBotCommand.class) {
                    List<String> path = new ArrayList<>(2);
                    path.add(base.getLabels().get(0));
                    path.add(child.getLabels().get(0));
                    return path;
                }
            }
        }
        return Arrays.asList("authme", "antibot");
    }
}
