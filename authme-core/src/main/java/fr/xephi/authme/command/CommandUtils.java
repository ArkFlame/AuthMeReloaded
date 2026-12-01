package fr.xephi.authme.command;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Utility functions for AuthMe commands and their {@link CommandDescription} objects.
 */
public final class CommandUtils {

    private CommandUtils() {
    }

    /**
     * Returns the player name supplied as first argument, or the sender's own name if none was given.
     * Console has no own account, so it receives {@code null} when no argument was provided.
     *
     * @param sender the command sender
     * @param arguments the command arguments
     * @return the name of the targeted player, or null for console without arguments
     */
    public static String getTargetPlayerName(CommandSender sender, List<String> arguments) {
        if (!arguments.isEmpty()) {
            return arguments.get(0);
        }
        return sender instanceof ConsoleCommandSender ? null : sender.getName();
    }

    /**
     * Returns the minimum number of arguments required for running the command (= number of mandatory arguments).
     *
     * @param command the command to process
     * @return min number of arguments required by the command
     */
    public static int getMinNumberOfArguments(CommandDescription command) {
        return command.getMinimumArguments();
    }

    /**
     * Returns the maximum number of arguments the command accepts.
     *
     * @param command the command to process
     * @return max number of arguments that may be passed to the command
     */
    public static int getMaxNumberOfArguments(CommandDescription command) {
        return command.getMaximumArguments();
    }

    /**
     * Constructs a hierarchical list of commands for the given command. The commands are in order:
     * the parents of the given command precede the provided command. For example, given the command
     * for {@code /authme register}, a list with {@code [{authme}, {authme register}]} is returned.
     *
     * @param command the command to build a parent list for
     * @return the parent list
     */
    public static List<CommandDescription> constructParentList(CommandDescription command) {
        List<CommandDescription> commands = new ArrayList<>();
        for (CommandDescription current = command; current != null; current = current.getParent()) {
            commands.add(current);
        }
        Collections.reverse(commands);
        return commands;
    }

    /**
     * Returns a textual representation of the command, e.g. {@code /authme register}.
     *
     * @param command the command to create the path for
     * @return the command string
     */
    public static String constructCommandPath(CommandDescription command) {
        StringBuilder sb = new StringBuilder();
        for (CommandDescription ancestor : constructParentList(command)) {
            sb.append(sb.length() == 0 ? "/" : " ").append(ancestor.getLabels().get(0));
        }
        return sb.toString();
    }

    /**
     * Constructs a command path with color formatting, based on the supplied labels. This includes
     * the command's arguments, as defined in the provided command description. The list of labels
     * must contain all labels to be used.
     *
     * @param command the command to read arguments from
     * @param correctLabels the labels to use (must be complete)
     * @return formatted command syntax incl. arguments
     */
    public static String buildSyntax(CommandDescription command, List<String> correctLabels) {
        StringBuilder syntax = new StringBuilder()
            .append(ChatColor.WHITE).append('/').append(correctLabels.get(0)).append(ChatColor.YELLOW);
        for (int i = 1; i < correctLabels.size(); ++i) {
            syntax.append(' ').append(correctLabels.get(i));
        }
        for (CommandArgumentDescription argument : command.getArguments()) {
            syntax.append(' ').append(formatArgument(argument));
        }
        return syntax.toString();
    }

    /**
     * Formats a command argument with the proper type of brackets.
     *
     * @param argument the argument to format
     * @return the formatted argument
     */
    public static String formatArgument(CommandArgumentDescription argument) {
        return argument.isOptional()
            ? "[" + argument.getName() + "]"
            : "<" + argument.getName() + ">";
    }

    /**
     * Splits raw command input into non-empty parts.
     *
     * @param input the raw command input, with or without a leading slash
     * @return command parts without empty entries
     */
    public static List<String> splitInput(String input) {
        String trimmed = input == null ? "" : input.trim();
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty()) {
            return Collections.emptyList();
        }
        // Split on the exact set Java's "\\s" matches, without compiling a pattern on every call.
        List<String> parts = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < trimmed.length(); ++i) {
            if (isWhitespace(trimmed.charAt(i))) {
                if (i > start) {
                    parts.add(trimmed.substring(start, i));
                }
                start = i + 1;
            }
        }
        if (start < trimmed.length()) {
            parts.add(trimmed.substring(start));
        }
        return parts;
    }

    private static boolean isWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }
}
