package fr.xephi.authme.command.help;

import fr.xephi.authme.command.CommandDescription;
import fr.xephi.authme.command.CommandUtils;
import fr.xephi.authme.command.TestCommandsUtil.TestLoginCommand;
import org.junit.jupiter.api.Test;

import static java.util.Arrays.asList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

/**
 * Tests that help lookups keep using the first registered command when labels are duplicated.
 */
class CommandHelpLookupTest {

    private static CommandDescription command(CommandDescription parent, String... labels) {
        return CommandDescription.builder()
            .parent(parent)
            .labels(labels)
            .description("description")
            .detailedDescription("Detailed description.")
            .executableCommand(TestLoginCommand.class)
            .register();
    }

    @Test
    void shouldResolveHelpPathFromFirstRegisteredCommand() {
        // given
        CommandDescription base = command(null, "base");
        CommandDescription first = command(base, "dup", "firstAlias");
        command(base, "DUP", "secondAlias");

        // when / then
        // The rejected command's alias is not valid for the first command, so help falls back to its first label.
        assertThat(HelpProvider.filterCorrectLabels(first, asList("base", "secondAlias")),
            equalTo(asList("base", "dup")));
        assertThat(HelpProvider.filterCorrectLabels(first, asList("base", "firstAlias")),
            equalTo(asList("base", "firstAlias")));
        assertThat(CommandUtils.constructParentList(first), contains(base, first));
        assertThat(first.getLabelCount(), equalTo(2));
    }
}
