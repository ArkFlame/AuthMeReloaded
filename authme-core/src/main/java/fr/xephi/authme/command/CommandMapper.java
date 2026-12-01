package fr.xephi.authme.command;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.command.executable.HelpCommand;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.util.StringUtils;
import fr.xephi.authme.util.Utils;
import org.bukkit.command.CommandSender;

import javax.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static fr.xephi.authme.command.FoundResultStatus.INCORRECT_ARGUMENTS;
import static fr.xephi.authme.command.FoundResultStatus.MISSING_BASE_COMMAND;
import static fr.xephi.authme.command.FoundResultStatus.UNKNOWN_LABEL;

/**
 * Maps incoming command parts to the correct {@link CommandDescription}.
 */
public class CommandMapper {

    private static final ConsoleLogger LOGGER = ConsoleLoggerFactory.get(CommandMapper.class);

    /**
     * The class of the help command, to which the base label should also be passed in the arguments.
     */
    private static final Class<? extends ExecutableCommand> HELP_COMMAND_CLASS = HelpCommand.class;

    /** Prefix that may be used in the base label to explicitly refer to this plugin. */
    private static final String AUTHME_PREFIX = "authme:";

    private final PermissionsManager permissionsManager;
    /** Immutable case-insensitive base-label lookup in registration order, computed once at construction. */
    private final Map<String, CommandDescription> baseCommandsByLabel;
    /** Immutable case-insensitive child-label lookup per base command, also in registration order. */
    private final Map<CommandDescription, Map<String, CommandDescription>> childrenByLabel;
    /** All executable classes, computed once at construction. */
    private final Set<Class<? extends ExecutableCommand>> commandClasses;

    @Inject
    public CommandMapper(CommandInitializer commandInitializer, PermissionsManager permissionsManager) {
        this.permissionsManager = permissionsManager;
        Map<String, CommandDescription> bases = new LinkedHashMap<>();
        Map<CommandDescription, Map<String, CommandDescription>> children = new LinkedHashMap<>();
        Set<Class<? extends ExecutableCommand>> classes = new HashSet<>();
        for (CommandDescription base : commandInitializer.getCommands()) {
            classes.add(base.getExecutableCommand());
            registerFirstLabel(bases, base.getLabels(), base, "base");
            Map<String, CommandDescription> baseChildren = new LinkedHashMap<>();
            String childScope = base.getLabels().isEmpty() ? "child"
                : "child of '" + base.getLabels().get(0) + "'";
            for (CommandDescription child : base.getChildren()) {
                classes.add(child.getExecutableCommand());
                registerFirstLabel(baseChildren, child.getLabels(), child, childScope);
            }
            children.put(base, Collections.unmodifiableMap(baseChildren));
        }
        this.baseCommandsByLabel = Collections.unmodifiableMap(bases);
        this.childrenByLabel = Collections.unmodifiableMap(children);
        this.commandClasses = Collections.unmodifiableSet(classes);
    }

    /**
     * Registers a label only if absent, so the first registered command deterministically wins.
     * Conflicts are reported once per rejected command, naming both the kept and the ignored command.
     */
    private static void registerFirstLabel(Map<String, CommandDescription> map, List<String> labels,
                                           CommandDescription command, String scope) {
        List<String> conflicting = new ArrayList<>(labels.size());
        for (String label : labels) {
            String key = label.toLowerCase(Locale.ROOT);
            CommandDescription existing = map.putIfAbsent(key, command);
            if (existing != null && existing != command) {
                conflicting.add(key);
            }
        }
        if (!conflicting.isEmpty()) {
            LOGGER.warning("Ignoring " + scope + " label(s) " + conflicting + " of '"
                + command.getDescription() + "': first registered command '"
                + map.get(conflicting.get(0)).getDescription() + "' is kept");
        }
    }

    /**
     * Map incoming command parts to a command. This processes all parts and distinguishes the labels from arguments.
     *
     * @param sender The command sender (null if none applicable)
     * @param parts The parts to map to commands and arguments
     * @return The generated {@link FoundCommandResult}
     */
    public FoundCommandResult mapPartsToCommand(CommandSender sender, List<String> parts) {
        CommandDescription base = Utils.isCollectionEmpty(parts) ? null : getBaseCommand(parts.get(0));
        if (base == null) {
            return new FoundCommandResult(null, parts, null, 0.0, MISSING_BASE_COMMAND);
        }

        // Prefer labels: /register help goes to "Help command", not "Register command" with argument 'help'
        List<String> remainingParts = parts.subList(1, parts.size());
        CommandDescription childCommand = getSuitableChild(base, remainingParts);
        if (childCommand != null) {
            List<String> labels = parts.subList(0, 2);
            List<String> arguments;
            if (HELP_COMMAND_CLASS == childCommand.getExecutableCommand()) {
                // For "/authme help register" the arguments are [register], but the help command needs
                // [authme, register] so that it can use the arguments as the path of the command to explain.
                arguments = new ArrayList<>(parts.size() - 1);
                arguments.add(labels.get(0));
                arguments.addAll(parts.subList(2, parts.size()));
            } else {
                arguments = parts.subList(2, parts.size());
            }
            return createResult(sender, childCommand, labels, arguments);
        } else if (hasSuitableArgumentCount(base, remainingParts.size())) {
            return createResult(sender, base, parts.subList(0, 1), remainingParts);
        }

        return getCommandWithSmallestDifference(sender, base, parts);
    }

    /**
     * Return all {@link ExecutableCommand} classes referenced in {@link CommandDescription} objects.
     *
     * @return all classes
     * @see CommandInitializer#getCommands
     */
    public Set<Class<? extends ExecutableCommand>> getCommandClasses() {
        return commandClasses;
    }

    /**
     * Suggests the labels that can follow the given input, for tab completion. The last part is treated as the
     * partial label being typed. Suggestions are derived from the immutable registration order, are de-duplicated
     * by the first-wins label maps, and exclude commands the sender may not use.
     *
     * @param sender the command sender, or null if no permission check should be made
     * @param parts  the command parts entered so far, with the partial label last (may be null or empty)
     * @return an immutable list of suggestions, possibly empty but never null
     */
    public List<String> getTabCompletions(CommandSender sender, List<String> parts) {
        Map<String, CommandDescription> candidates;
        String prefix;
        if (parts == null || parts.isEmpty()) {
            candidates = baseCommandsByLabel;
            prefix = "";
        } else if (parts.size() == 1) {
            candidates = baseCommandsByLabel;
            prefix = stripPrefix(parts.get(0));
        } else if (parts.size() == 2) {
            CommandDescription base = getBaseCommand(parts.get(0));
            candidates = base == null ? null : childrenByLabel.get(base);
            prefix = parts.get(1);
        } else {
            return Collections.emptyList();
        }
        if (candidates == null) {
            return Collections.emptyList();
        }

        List<String> suggestions = new ArrayList<>();
        for (Map.Entry<String, CommandDescription> entry : candidates.entrySet()) {
            if (startsWithIgnoreCase(entry.getKey(), prefix)
                && (sender == null
                    || permissionsManager.hasPermission(sender, entry.getValue().getPermission()))) {
                suggestions.add(entry.getKey());
            }
        }
        return suggestions.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(suggestions);
    }

    private static boolean startsWithIgnoreCase(String value, String prefix) {
        String safePrefix = prefix == null ? "" : prefix;
        return safePrefix.isEmpty() || value.regionMatches(true, 0, safePrefix, 0, safePrefix.length());
    }

    /**
     * Return the command whose label matches the given parts the best. This method is called when
     * a successful mapping could not be performed.
     *
     * @param sender the command sender, or null if no permission check should be made
     * @param base the base command
     * @param parts the command parts
     * @return the closest result
     */
    private FoundCommandResult getCommandWithSmallestDifference(CommandSender sender, CommandDescription base,
                                                                List<String> parts) {
        // Return the base command with incorrect arg count error if we only have one part
        if (parts.size() <= 1) {
            return new FoundCommandResult(base, parts, Collections.emptyList(), 0.0,
                errorStatusFor(sender, base, INCORRECT_ARGUMENTS));
        }

        final String childLabel = parts.get(1);
        CommandDescription closestCommand = null;
        double minDifference = 0.0;
        for (CommandDescription child : base.getChildren()) {
            double difference = getLabelDifference(child, childLabel);
            if (closestCommand == null || Double.compare(difference, minDifference) < 0) {
                closestCommand = child;
                minDifference = difference;
            }
        }

        // base command may have no children, in which case we return the base command with incorrect arguments error
        if (closestCommand == null) {
            return new FoundCommandResult(base, parts.subList(0, 1), parts.subList(1, parts.size()), 0.0,
                errorStatusFor(sender, base, INCORRECT_ARGUMENTS));
        }

        FoundResultStatus status = (minDifference == 0.0) ? INCORRECT_ARGUMENTS : UNKNOWN_LABEL;
        status = errorStatusFor(sender, closestCommand, status);
        final int partsSize = parts.size();
        List<String> labels = parts.subList(0, Math.min(closestCommand.getLabelCount(), partsSize));
        List<String> arguments = (labels.size() == partsSize)
            ? Collections.emptyList()
            : parts.subList(labels.size(), partsSize);
        return new FoundCommandResult(closestCommand, labels, arguments, minDifference, status);
    }

    /**
     * Returns the error status, or {@link FoundResultStatus#NO_PERMISSION} when the sender may not use the
     * command the error refers to. This keeps usage and "did you mean" suggestions from leaking command paths
     * to unauthorized senders, mirroring the check done by {@link #createResult}.
     */
    private FoundResultStatus errorStatusFor(CommandSender sender, CommandDescription command,
                                             FoundResultStatus errorStatus) {
        if (sender != null && !permissionsManager.hasPermission(sender, command.getPermission())) {
            return FoundResultStatus.NO_PERMISSION;
        }
        return errorStatus;
    }

    private CommandDescription getBaseCommand(String label) {
        return baseCommandsByLabel.get(stripPrefix(label).toLowerCase(Locale.ROOT));
    }

    private static String stripPrefix(String label) {
        if (label == null) {
            return "";
        }
        return label.regionMatches(true, 0, AUTHME_PREFIX, 0, AUTHME_PREFIX.length())
            ? label.substring(AUTHME_PREFIX.length()) : label;
    }

    /**
     * Return a child from a base command if the label and the argument count match.
     *
     * @param baseCommand The base command whose children should be checked
     * @param parts The command parts received from the invocation; the first item is the potential label and any
     *              other items are command arguments. The first initial part that led to the base command should not
     *              be present.
     *
     * @return A command if there was a complete match (including proper argument count), null otherwise
     */
    private CommandDescription getSuitableChild(CommandDescription baseCommand, List<String> parts) {
        if (Utils.isCollectionEmpty(parts)) {
            return null;
        }

        Map<String, CommandDescription> children = childrenByLabel.get(baseCommand);
        CommandDescription child = children == null ? null
            : children.get(parts.get(0).toLowerCase(Locale.ROOT));
        return child != null && hasSuitableArgumentCount(child, parts.size() - 1) ? child : null;
    }

    private FoundCommandResult createResult(CommandSender sender, CommandDescription command,
                                            List<String> labels, List<String> arguments) {
        FoundResultStatus status = sender != null && !permissionsManager.hasPermission(sender, command.getPermission())
            ? FoundResultStatus.NO_PERMISSION : FoundResultStatus.SUCCESS;
        return new FoundCommandResult(command, labels, arguments, 0.0, status);
    }

    private static boolean hasSuitableArgumentCount(CommandDescription command, int argumentCount) {
        return argumentCount >= command.getMinimumArguments()
            && argumentCount <= command.getMaximumArguments();
    }

    private static double getLabelDifference(CommandDescription command, String givenLabel) {
        if (command.getLabels().isEmpty()) {
            return Double.MAX_VALUE;
        }
        double minDifference = Double.MAX_VALUE;
        for (String label : command.getLabels()) {
            minDifference = Math.min(minDifference, StringUtils.getDifference(label, givenLabel));
        }
        return minDifference;
    }

}
