package fr.xephi.authme.command.executable;

import fr.xephi.authme.util.StringUtils;

import java.util.List;

/**
 * Safe access to command arguments for commands that read them directly.
 */
public final class CommandArguments {

    private CommandArguments() {
    }

    /**
     * Returns the argument at the given index, or {@code null} if it is absent, null or blank.
     * Commands can use this to reject bad input before hitting the database or sending messages.
     *
     * @param arguments the command arguments, possibly null
     * @param index the zero-based argument index
     * @return the argument, or null if there is no usable value at that index
     */
    public static String getOrNull(List<String> arguments, int index) {
        if (arguments == null || index < 0 || index >= arguments.size()) {
            return null;
        }
        String value = arguments.get(index);
        return StringUtils.isBlank(value) ? null : value;
    }
}
