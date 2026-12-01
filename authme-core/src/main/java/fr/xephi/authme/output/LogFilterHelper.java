package fr.xephi.authme.output;

import com.google.common.annotations.VisibleForTesting;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Service class for the log filters.
 */
final class LogFilterHelper {

    @VisibleForTesting
    static final List<String> COMMANDS_TO_SKIP = withAndWithoutAuthMePrefix(
        "/login ", "/l ", "/log ", "/register ", "/reg ", "/unregister ", "/unreg ",
        "/changepassword ", "/cp ", "/changepass ", "/authme register ", "/authme reg ", "/authme r ",
        "/authme changepassword ", "/authme password ", "/authme changepass ", "/authme cp ", "/email setpassword ",
        "/email code ", "/totp code ", "/totp c ", "/2fa code ", "/2fa c ");

    private LogFilterHelper() {
        // Util class
    }

    /**
     * Validate a message and return whether the message contains a sensitive AuthMe command.
     *
     * @param message The message to verify
     *
     * @return True if it is a sensitive AuthMe command, false otherwise
     */
    static boolean isSensitiveAuthMeCommand(String message) {
        // Most log lines are not command lines, so look for the (ASCII) marker without
        // allocating a lowercased copy of the whole message first.
        return message != null
            && containsIgnoreCase(message, "issued server command:")
            && containsAnyIgnoreCase(message, COMMANDS_TO_SKIP);
    }

    private static boolean containsIgnoreCase(String text, String search) {
        for (int i = text.length() - search.length(); i >= 0; --i) {
            if (text.regionMatches(true, i, search, 0, search.length())) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAnyIgnoreCase(String text, List<String> searches) {
        for (String search : searches) {
            if (containsIgnoreCase(text, search)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> withAndWithoutAuthMePrefix(String... commands) {
        List<String> commandList = new ArrayList<>(commands.length * 2);
        for (String command : commands) {
            commandList.add(command);
            commandList.add("/authme:" + command.substring(1));
        }
        return Collections.unmodifiableList(commandList);
    }
}
