package fr.xephi.authme.output;

import fr.xephi.authme.command.CommandDescription;
import fr.xephi.authme.command.CommandInitializer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static fr.xephi.authme.output.LogFilterTestData.NORMAL_COMMAND;
import static fr.xephi.authme.output.LogFilterTestData.SENSITIVE_COMMAND;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link LogFilterHelper}.
 */
class LogFilterHelperTest {

    private static final List<CommandDescription> ALL_COMMANDS = new CommandInitializer().getCommands();

    /**
     * Checks that {@link LogFilterHelper#COMMANDS_TO_SKIP} contains the entries we expect
     * (commands with password or one-time code argument).
     */
    @Test
    void shouldBlacklistAllSensitiveCommands() {
        List<CommandDescription> sensitiveCommands = Arrays.asList(
            getCommand("register"), getCommand("login"), getCommand("changepassword"), getCommand("unregister"),
            getCommand("authme", "register"), getCommand("authme", "changepassword"),
            getCommand("email", "setpassword"), getCommand("email", "code"), getCommand("totp", "code")
        );
        // Build array with entries like "/register ", "/authme cp ", "/authme changepass "
        String[] expectedEntries = sensitiveCommands.stream()
            .flatMap(cmd -> buildCommandSyntaxes(cmd).stream())
            .map(syntax -> syntax + " ")
            .toArray(String[]::new);

        assertThat(LogFilterHelper.COMMANDS_TO_SKIP, containsInAnyOrder(expectedEntries));
    }

    @Test
    void shouldDetectSensitiveCommandsWithoutCaseSensitiveLowercasing() {
        assertThat(LogFilterHelper.isSensitiveAuthMeCommand(
            "User ISSUED SERVER COMMAND: /LOGIN secret"), equalTo(true));
        assertThat(LogFilterHelper.isSensitiveAuthMeCommand(SENSITIVE_COMMAND), equalTo(true));
        assertThat(LogFilterHelper.isSensitiveAuthMeCommand(NORMAL_COMMAND), equalTo(false));
        assertThat(LogFilterHelper.isSensitiveAuthMeCommand(null), equalTo(false));
    }

    private static CommandDescription getCommand(String label) {
        return findCommandWithLabel(label, ALL_COMMANDS);
    }

    private static CommandDescription getCommand(String parentLabel, String childLabel) {
        return findCommandWithLabel(childLabel, getCommand(parentLabel).getChildren());
    }

    private static CommandDescription findCommandWithLabel(String label, List<CommandDescription> commands) {
        return commands.stream()
            .filter(cmd -> cmd.getLabels().contains(label))
            .findFirst().orElseThrow(() -> new IllegalArgumentException(label));
    }

    /**
     * Returns all "command syntaxes" from which the given command can be reached, e.g.
     * "/authme changepassword", "/authme changepass", "/authme cp", "/authme:authme changepassword".
     *
     * @param command the command to build syntaxes for
     * @return command syntaxes
     */
    private static List<String> buildCommandSyntaxes(CommandDescription command) {
        List<String> prefixes = getCommandPrefixes(command);
        List<String> syntaxes = new ArrayList<>();
        for (String label : command.getLabels()) {
            for (String prefix : prefixes) {
                syntaxes.add(prefix + label);
            }
        }
        return syntaxes;
    }

    private static List<String> getCommandPrefixes(CommandDescription command) {
        if (command.getParent() == null) {
            return Arrays.asList("/", "/authme:");
        }
        List<String> prefixes = new ArrayList<>();
        for (String label : command.getParent().getLabels()) {
            prefixes.add("/" + label + " ");
            prefixes.add("/authme:" + label + " ");
        }
        return prefixes;
    }
}
