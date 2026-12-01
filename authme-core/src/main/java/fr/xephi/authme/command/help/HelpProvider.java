package fr.xephi.authme.command.help;

import com.google.common.annotations.VisibleForTesting;
import fr.xephi.authme.command.CommandArgumentDescription;
import fr.xephi.authme.command.CommandDescription;
import fr.xephi.authme.command.CommandUtils;
import fr.xephi.authme.command.FoundCommandResult;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.message.PlayerLocaleResolver;
import fr.xephi.authme.permission.DefaultPermission;
import fr.xephi.authme.permission.PermissionNode;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.platform.BukkitCompatibilityAdapter;
import fr.xephi.authme.settings.Settings;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

import javax.inject.Inject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static fr.xephi.authme.command.help.HelpSection.DETAILED_DESCRIPTION;
import static fr.xephi.authme.command.help.HelpSection.SHORT_DESCRIPTION;
import static java.util.Collections.singletonList;

/**
 * Help syntax generator for AuthMe commands.
 */
public class HelpProvider implements Reloadable {

    // --- Bit flags ---
    /** Set to show a command overview. */
    public static final int SHOW_COMMAND          = 0x001;
    /** Set to show the description of the command. */
    public static final int SHOW_DESCRIPTION      = 0x002;
    /** Set to show the detailed description of the command. */
    public static final int SHOW_LONG_DESCRIPTION = 0x004;
    /** Set to include the arguments the command takes. */
    public static final int SHOW_ARGUMENTS        = 0x008;
    /** Set to show the permissions required to execute the command. */
    public static final int SHOW_PERMISSIONS      = 0x010;
    /** Set to show alternative labels for the command. */
    public static final int SHOW_ALTERNATIVES     = 0x020;
    /** Set to show the child commands of the command. */
    public static final int SHOW_CHILDREN         = 0x040;

    /** Shortcut for setting all options. */
    public static final int ALL_OPTIONS = ~0;
    /** Upper bound for cached help lines, so client-controlled locales cannot grow the cache without bound. */
    private static final int HELP_CACHE_MAX_ENTRIES = 256;

    private final PermissionsManager permissionsManager;
    private final HelpMessagesService helpMessagesService;
    private final Settings settings;
    private final BukkitCompatibilityAdapter compatibilityAdapter;
    /** int with bit flags set corresponding to the above constants for enabled sections; -1 if not yet computed. */
    private volatile int enabledSections = -1;
    /** Immutable help lines for sender-independent output, invalidated only by {@link #reload()}. */
    private final Map<HelpCacheKey, List<String>> helpLinesCache = new BoundedHelpCache();

    @Inject
    HelpProvider(PermissionsManager permissionsManager, HelpMessagesService helpMessagesService, Settings settings,
                 BukkitCompatibilityAdapter compatibilityAdapter) {
        this.permissionsManager = permissionsManager;
        this.helpMessagesService = helpMessagesService;
        this.settings = settings;
        this.compatibilityAdapter = compatibilityAdapter;
    }

    /**
     * Builds the help messages based on the provided arguments.
     *
     * @param sender the sender to evaluate permissions with
     * @param result the command result to create help for
     * @param options output options
     * @return the generated help messages
     */
    private List<String> buildHelpOutput(CommandSender sender, FoundCommandResult result, int options) {
        CommandDescription matchedCommand = result.getCommandDescription();
        if (matchedCommand == null) {
            return singletonList(ChatColor.DARK_RED + "Failed to retrieve any help information!");
        }

        options = filterDisabledSections(options);
        if (options == 0) {
            return Collections.emptyList();
        }
        String language = PlayerLocaleResolver.resolveLanguage(settings, sender, compatibilityAdapter);
        CommandDescription command = helpMessagesService.buildLocalizedDescription(matchedCommand, language);
        List<String> correctLabels = filterCorrectLabels(command, result.getLabels());

        // Permission output depends on the sender; everything else is stable until a reload.
        boolean cacheable = sender == null || !hasFlag(SHOW_PERMISSIONS, options);
        HelpCacheKey key = cacheable ? new HelpCacheKey(matchedCommand, correctLabels, options, language) : null;
        if (key != null) {
            List<String> cached = getCachedLines(key);
            if (cached != null) {
                return cached;
            }
        }

        List<String> lines = new ArrayList<>();
        String header = helpMessagesService.getMessage(HelpMessage.HEADER, language);
        if (!header.isEmpty()) {
            lines.add(ChatColor.GOLD + header);
        }
        if (hasFlag(SHOW_COMMAND, options)) {
            lines.add(ChatColor.GOLD + helpMessagesService.getMessage(HelpSection.COMMAND, language) + ": "
                + CommandUtils.buildSyntax(command, correctLabels));
        }
        if (hasFlag(SHOW_DESCRIPTION, options)) {
            lines.add(ChatColor.GOLD + helpMessagesService.getMessage(SHORT_DESCRIPTION, language) + ": "
                + ChatColor.WHITE + command.getDescription());
        }
        if (hasFlag(SHOW_LONG_DESCRIPTION, options)) {
            addSectionHeader(lines, DETAILED_DESCRIPTION, language);
            lines.add(ChatColor.WHITE + " " + command.getDetailedDescription());
        }
        if (hasFlag(SHOW_ARGUMENTS, options)) {
            addArgumentsInfo(command, lines, language);
        }
        if (hasFlag(SHOW_PERMISSIONS, options) && sender != null) {
            addPermissionsInfo(command, sender, lines, language);
        }
        if (hasFlag(SHOW_ALTERNATIVES, options)) {
            addAlternativesInfo(command, correctLabels, lines, language);
        }
        if (hasFlag(SHOW_CHILDREN, options)) {
            addChildrenInfo(command, correctLabels, lines, language);
        }
        return key == null ? lines : cacheLines(key, lines);
    }

    private List<String> getCachedLines(HelpCacheKey key) {
        synchronized (helpLinesCache) {
            return helpLinesCache.get(key);
        }
    }

    private List<String> cacheLines(HelpCacheKey key, List<String> lines) {
        List<String> immutableLines = Collections.unmodifiableList(new ArrayList<>(lines));
        synchronized (helpLinesCache) {
            helpLinesCache.put(key, immutableLines);
        }
        return immutableLines;
    }

    /**
     * Outputs the help for a given command.
     *
     * @param sender the sender to output the help to
     * @param result the result to output information about
     * @param options output options
     */
    public void outputHelp(CommandSender sender, FoundCommandResult result, int options) {
        for (String line : buildHelpOutput(sender, result, options)) {
            sender.sendMessage(line);
        }
    }

    @Override
    public void reload() {
        // We don't know about the reloading order of the classes, i.e. we cannot assume that HelpMessagesService
        // has already been reloaded. So reset the enabledSections flags and cached lines; both are rebuilt on demand.
        enabledSections = -1;
        synchronized (helpLinesCache) {
            helpLinesCache.clear();
        }
    }

    /**
     * Removes any disabled sections from the options. Sections are considered disabled
     * if the translated text for the section is empty.
     *
     * @param options the options to process
     * @return the options without any disabled sections
     */
    @SuppressWarnings("checkstyle:BooleanExpressionComplexity")
    private int filterDisabledSections(int options) {
        int sections = enabledSections;
        if (sections == -1) {
            sections = flagFor(HelpSection.COMMAND, SHOW_COMMAND)
                | flagFor(HelpSection.SHORT_DESCRIPTION, SHOW_DESCRIPTION)
                | flagFor(HelpSection.DETAILED_DESCRIPTION, SHOW_LONG_DESCRIPTION)
                | flagFor(HelpSection.ARGUMENTS, SHOW_ARGUMENTS)
                | flagFor(HelpSection.PERMISSIONS, SHOW_PERMISSIONS)
                | flagFor(HelpSection.ALTERNATIVES, SHOW_ALTERNATIVES)
                | flagFor(HelpSection.CHILDREN, SHOW_CHILDREN);
            enabledSections = sections;
        }
        return options & sections;
    }

    private int flagFor(HelpSection section, int flag) {
        return helpMessagesService.getMessage(section).isEmpty() ? 0 : flag;
    }

    private void addSectionHeader(List<String> lines, HelpSection section, String language) {
        lines.add(ChatColor.GOLD + helpMessagesService.getMessage(section, language) + ":");
    }

    /**
     * Adds help info about the given command's arguments into the provided list.
     *
     * @param command the command to generate arguments info for
     * @param lines the output collection to add the info to
     */
    private void addArgumentsInfo(CommandDescription command, List<String> lines, String language) {
        List<CommandArgumentDescription> arguments = command.getArguments();
        if (arguments.isEmpty()) {
            return;
        }

        addSectionHeader(lines, HelpSection.ARGUMENTS, language);
        for (CommandArgumentDescription argument : arguments) {
            StringBuilder argumentLine = new StringBuilder()
                .append(" ").append(ChatColor.YELLOW).append(ChatColor.ITALIC).append(argument.getName())
                .append(": ").append(ChatColor.WHITE).append(argument.getDescription());

            if (argument.isOptional()) {
                argumentLine.append(ChatColor.GRAY).append(ChatColor.ITALIC)
                    .append(" (").append(helpMessagesService.getMessage(HelpMessage.OPTIONAL, language)).append(")");
            }
            lines.add(argumentLine.toString());
        }
    }

    /**
     * Adds help info about the given command's alternative labels into the provided list.
     *
     * @param command the command for which to generate info about its labels
     * @param correctLabels labels used to access the command (sanitized)
     * @param lines the output collection to add the info to
     */
    private void addAlternativesInfo(CommandDescription command, List<String> correctLabels, List<String> lines,
                                     String language) {
        List<String> labels = command.getLabels();
        if (labels.size() <= 1) {
            return;
        }

        addSectionHeader(lines, HelpSection.ALTERNATIVES, language);

        // Label with which the command was called -> don't show it as an alternative
        boolean hasParentLabel = correctLabels.size() > 1;
        String usedLabel = correctLabels.get(hasParentLabel ? 1 : 0);

        // Create a list of alternatives, e.g. "reg" -> [authme, reg]
        for (String label : labels) {
            if (!label.equalsIgnoreCase(usedLabel)) {
                List<String> commandLabels = hasParentLabel
                    ? Arrays.asList(correctLabels.get(0), label) : singletonList(label);
                lines.add(" " + CommandUtils.buildSyntax(command, commandLabels));
            }
        }
    }

    /**
     * Adds help info about the given command's permissions into the provided list.
     *
     * @param command the command to generate permissions info for
     * @param sender the command sender, used to evaluate permissions
     * @param lines the output collection to add the info to
     */
    private void addPermissionsInfo(CommandDescription command, CommandSender sender, List<String> lines,
                                    String language) {
        PermissionNode permission = command.getPermission();
        if (permission == null) {
            return;
        }
        addSectionHeader(lines, HelpSection.PERMISSIONS, language);

        boolean hasPermission = permissionsManager.hasPermission(sender, permission);
        String permissionText = helpMessagesService.getMessage(
            hasPermission ? HelpMessage.HAS_PERMISSION : HelpMessage.NO_PERMISSION, language);
        lines.add(" " + ChatColor.YELLOW + ChatColor.ITALIC + permission.getNode() + ChatColor.GRAY
            + " (" + permissionText + ")");

        // Addendum to the line to specify whether the sender has permission or not when default is OP_ONLY
        final DefaultPermission defaultPermission = permission.getDefaultPermission();
        String addendum = DefaultPermission.OP_ONLY.equals(defaultPermission)
            ? " (" + helpMessagesService.getMessage(defaultPermission.evaluate(sender)
                ? HelpMessage.HAS_PERMISSION : HelpMessage.NO_PERMISSION, language) + ")"
            : "";
        lines.add(ChatColor.GOLD + helpMessagesService.getMessage(HelpMessage.DEFAULT, language) + ": "
            + ChatColor.GRAY + ChatColor.ITALIC + helpMessagesService.getMessage(defaultPermission, language)
            + addendum);

        // Evaluate if the sender has permission to the command
        lines.add(ChatColor.GOLD + " " + helpMessagesService.getMessage(HelpMessage.RESULT, language)
            + ": " + (hasPermission ? ChatColor.GREEN : ChatColor.DARK_RED) + ChatColor.ITALIC + permissionText);
    }

    /**
     * Adds help info about the given command's child command into the provided list.
     *
     * @param command the command for which to generate info about its child commands
     * @param correctLabels the labels used to access the given command (sanitized)
     * @param lines the output collection to add the info to
     */
    private void addChildrenInfo(CommandDescription command, List<String> correctLabels, List<String> lines,
                                 String language) {
        List<CommandDescription> children = command.getChildren();
        if (children.isEmpty()) {
            return;
        }

        addSectionHeader(lines, HelpSection.CHILDREN, language);
        String parentCommandPath = String.join(" ", correctLabels);
        for (CommandDescription child : children) {
            lines.add(" /" + parentCommandPath + " " + child.getLabels().get(0)
                + ChatColor.GRAY + ChatColor.ITALIC + ": " + helpMessagesService.getDescription(child, language));
        }
    }

    private static boolean hasFlag(int flag, int options) {
        return (flag & options) != 0;
    }

    /**
     * Returns a list of labels for the given command, using the labels from the provided labels list
     * as long as they are correct.
     * <p>
     * Background: commands may have multiple labels (e.g. /authme register vs. /authme reg). It is interesting
     * for us to keep with which label the user requested the command. At the same time, when a user inputs a
     * non-existent label, we try to find the most similar one. This method keeps all labels that exists and will
     * default to the command's first label when an invalid label is encountered.
     * <p>
     * Examples:
     *   command = "authme register", labels = {authme, egister}. Output: {authme, register}
     *   command = "authme register", labels = {authme, reg}.     Output: {authme, reg}
     *
     * @param command the command to compare the labels against
     * @param labels the labels as input by the user
     * @return list of correct labels, keeping the user's input where possible
     */
    @VisibleForTesting
    static List<String> filterCorrectLabels(CommandDescription command, List<String> labels) {
        List<CommandDescription> commands = CommandUtils.constructParentList(command);
        List<String> correctLabels = new ArrayList<>(commands.size());
        boolean foundIncorrectLabel = false;
        for (int i = 0; i < commands.size(); ++i) {
            if (!foundIncorrectLabel && i < labels.size() && commands.get(i).hasLabel(labels.get(i))) {
                correctLabels.add(labels.get(i));
            } else {
                foundIncorrectLabel = true;
                correctLabels.add(commands.get(i).getLabels().get(0));
            }
        }
        return correctLabels;
    }

    /** Key for help lines that do not depend on the sender's permissions. */
    private static final class HelpCacheKey {
        private final CommandDescription command;
        private final List<String> labels;
        private final int options;
        private final String language;

        HelpCacheKey(CommandDescription command, List<String> labels, int options, String language) {
            this.command = command;
            this.labels = Collections.unmodifiableList(new ArrayList<>(labels));
            this.options = options;
            this.language = language;
        }

        @Override
        public boolean equals(Object object) {
            if (this == object) {
                return true;
            }
            if (!(object instanceof HelpCacheKey)) {
                return false;
            }
            HelpCacheKey other = (HelpCacheKey) object;
            return options == other.options && command == other.command
                && Objects.equals(labels, other.labels) && Objects.equals(language, other.language);
        }

        @Override
        public int hashCode() {
            return Objects.hash(command, labels, options, language);
        }
    }

    /** Access-ordered cache that evicts the oldest entry once the configured cap is exceeded. */
    private static final class BoundedHelpCache extends LinkedHashMap<HelpCacheKey, List<String>> {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<HelpCacheKey, List<String>> eldest) {
            return size() > HELP_CACHE_MAX_ENTRIES;
        }
    }

}
