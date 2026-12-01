package fr.xephi.authme.command;

import ch.jalu.injector.factory.Factory;
import fr.xephi.authme.command.help.HelpProvider;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.util.StringUtils;
import org.bukkit.command.CommandSender;

import javax.inject.Inject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The AuthMe command handler, responsible for invoking the correct {@link ExecutableCommand} based on incoming
 * command labels or for displaying a help message for unknown command labels.
 */
public class CommandHandler {

    /**
     * The threshold for suggesting a similar command. If the difference is below this value, we will
     * ask the player whether he meant the similar command.
     */
    private static final double SUGGEST_COMMAND_THRESHOLD = 0.75;

    private final CommandMapper commandMapper;
    private final PermissionsManager permissionsManager;
    private final Messages messages;
    private final HelpProvider helpProvider;

    /**
     * Map with ExecutableCommand children. The key is the type of the value.
     */
    private final Map<Class<? extends ExecutableCommand>, ExecutableCommand> commands;

    @Inject
    CommandHandler(Factory<ExecutableCommand> commandFactory, CommandMapper commandMapper,
                   PermissionsManager permissionsManager, Messages messages, HelpProvider helpProvider) {
        this.commandMapper = commandMapper;
        this.permissionsManager = permissionsManager;
        this.messages = messages;
        this.helpProvider = helpProvider;
        Set<Class<? extends ExecutableCommand>> commandClasses = commandMapper.getCommandClasses();
        commands = new HashMap<>(commandClasses.size());
        for (Class<? extends ExecutableCommand> clazz : commandClasses) {
            commands.put(clazz, commandFactory.newInstance(clazz));
        }
    }

    /**
     * Map a command that was invoked to the proper {@link CommandDescription} or return a useful error
     * message upon failure.
     *
     * @param sender             The command sender.
     * @param bukkitCommandLabel The command label (Bukkit).
     * @param bukkitArgs         The command arguments (Bukkit).
     *
     * @return True if the command was executed, false otherwise.
     */
    public boolean processCommand(CommandSender sender, String bukkitCommandLabel, String[] bukkitArgs) {
        // Add the Bukkit command label to the front so we get a list like [authme, register, bobby, mysecret].
        List<String> parts = new ArrayList<>(bukkitArgs == null ? 1 : bukkitArgs.length + 1);
        addNonBlank(parts, bukkitCommandLabel);
        if (bukkitArgs != null) {
            for (String argument : bukkitArgs) {
                addNonBlank(parts, argument);
            }
        }

        return processFilteredCommand(sender, parts);
    }

    /**
     * Processes a command represented as pre-split parts.
     *
     * @param sender the command sender
     * @param parts the command input split into label and arguments
     * @return true if the command was executed, false otherwise
     */
    public boolean processCommand(CommandSender sender, List<String> parts) {
        List<String> nonEmptyParts = new ArrayList<>(parts == null ? 0 : parts.size());
        if (parts != null) {
            for (String part : parts) {
                addNonBlank(nonEmptyParts, part);
            }
        }
        return processFilteredCommand(sender, nonEmptyParts);
    }

    private static void addNonBlank(List<String> parts, String part) {
        if (!StringUtils.isBlank(part)) {
            parts.add(part);
        }
    }

    /**
     * Returns command label suggestions for the given input. Delegates to the immutable lookup held by
     * {@link CommandMapper}, so no command tree is traversed for each keystroke.
     *
     * @param sender the command sender, or null if no permission check should be made
     * @param parts  the command parts entered so far, with the partial label last
     * @return immutable list of suggestions, possibly empty but never null
     */
    public List<String> getTabCompletions(CommandSender sender, List<String> parts) {
        return commandMapper.getTabCompletions(sender, parts);
    }

    /**
     * Returns tab completions for a platform command invocation. Platforms pass the command label and its
     * arguments without a trailing empty argument, so an empty remainder is represented explicitly.
     *
     * @param sender the command sender, or null if no permission check should be made
     * @param commandLabel the invoked command label
     * @param args the arguments entered after the label
     * @return immutable list of suggestions, possibly empty but never null
     */
    public List<String> getTabCompletions(CommandSender sender, String commandLabel, String[] args) {
        List<String> parts = new ArrayList<>((args == null ? 0 : args.length) + 2);
        addNonBlank(parts, commandLabel);
        if (args != null) {
            for (String argument : args) {
                parts.add(argument == null ? "" : argument);
            }
        }
        if (args == null || args.length == 0) {
            parts.add("");
        }
        return commandMapper.getTabCompletions(sender, parts);
    }

    private boolean processFilteredCommand(CommandSender sender, List<String> parts) {
        FoundCommandResult result = commandMapper.mapPartsToCommand(sender, parts);
        handleCommandResult(sender, result);
        return !FoundResultStatus.MISSING_BASE_COMMAND.equals(result.getResultStatus());
    }

    /**
     * Processes the given {@link FoundCommandResult} for the provided command sender.
     *
     * @param sender the command sender who executed the command
     * @param result the command mapping result
     */
    private void handleCommandResult(CommandSender sender, FoundCommandResult result) {
        switch (result.getResultStatus()) {
            case SUCCESS:
                getExecutableCommand(result).executeCommand(sender, result.getArguments());
                break;
            case MISSING_BASE_COMMAND:
                messages.send(sender, MessageKey.COMMAND_FAILED_TO_PARSE);
                break;
            case INCORRECT_ARGUMENTS:
                sendImproperArgumentsMessage(sender, result);
                break;
            case UNKNOWN_LABEL:
                sendUnknownCommandMessage(sender, result);
                break;
            case NO_PERMISSION:
                messages.send(sender, MessageKey.NO_PERMISSION);
                break;
            default:
                throw new IllegalStateException("Unknown result status '" + result.getResultStatus() + "'");
        }
    }

    private ExecutableCommand getExecutableCommand(FoundCommandResult result) {
        return commands.get(result.getCommandDescription().getExecutableCommand());
    }

    /**
     * Show an "unknown command" message to the user and suggest an existing command if its similarity is within
     * the defined threshold.
     *
     * @param sender The command sender
     * @param result The command that was found during the mapping process
     */
    private void sendUnknownCommandMessage(CommandSender sender, FoundCommandResult result) {
        messages.send(sender, MessageKey.UNKNOWN_COMMAND);

        // Show a command suggestion if available and the difference isn't too big
        CommandDescription command = result.getCommandDescription();
        if (command != null && result.getDifference() <= SUGGEST_COMMAND_THRESHOLD) {
            messages.send(sender, MessageKey.COMMAND_DID_YOU_MEAN,
                CommandUtils.constructCommandPath(command));
        }

        List<String> labels = result.getLabels();
        if (!labels.isEmpty()) {
            messages.send(sender, MessageKey.COMMAND_SEE_HELP, labels.get(0) + " help");
        }
    }

    private void sendImproperArgumentsMessage(CommandSender sender, FoundCommandResult result) {
        MessageKey usageMessage = getExecutableCommand(result).getArgumentsMismatchMessage();
        if (usageMessage != null) {
            messages.send(sender, usageMessage);
            return;
        }

        messages.send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
        helpProvider.outputHelp(sender, result, HelpProvider.SHOW_ARGUMENTS);

        List<String> labels = result.getLabels();
        if (labels.isEmpty()) {
            return;
        }
        String childLabel = labels.size() >= 2 ? labels.get(1) : "";
        String cmdPath = labels.get(0) + " help" + (childLabel.isEmpty() ? "" : " " + childLabel);
        messages.send(sender, MessageKey.COMMAND_DETAILED_HELP, cmdPath);
    }
}
