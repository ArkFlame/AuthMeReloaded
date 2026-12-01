package fr.xephi.authme.command;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.command.TestCommandsUtil.TestLoginCommand;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static java.util.Arrays.asList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for command registration and the deterministic handling of duplicate labels.
 */
class CommandRegistrationTest {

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
    void shouldKeepFirstCommandForDuplicateLabel() {
        // given / when
        CommandDescription base = command(null, "base");
        CommandDescription first = command(base, "dup", "firstAlias");
        CommandDescription rejected = command(base, "DUP", "secondAlias");

        // then
        assertThat(base.getChildren(), contains(first));
        assertThat(base.getChildren(), not(hasItem(rejected)));
        assertThat(first.getLabels(), contains("dup", "firstAlias"));
        assertThat(TestCommandsUtil.getCommandWithLabel(base.getChildren(), "dup"), equalTo(first));
        assertThat(first.hasLabel("secondAlias"), equalTo(false));
    }

    @Test
    void shouldAllowSameLabelUnderDifferentParents() {
        // given / when
        CommandDescription firstBase = command(null, "first");
        CommandDescription secondBase = command(null, "second");
        CommandDescription firstChild = command(firstBase, "shared");
        CommandDescription secondChild = command(secondBase, "shared");

        // then
        assertThat(firstBase.getChildren(), contains(firstChild));
        assertThat(secondBase.getChildren(), contains(secondChild));
    }

    @Test
    void shouldLogOneWarningListingAllConflictingLabels() {
        // given
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        List<String> warnings = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel() == Level.WARNING) {
                    warnings.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
                // nothing to flush
            }

            @Override
            public void close() {
                // nothing to close
            }
        };
        logger.addHandler(handler);
        ConsoleLogger.initialize(logger, null);
        try {
            // when
            CommandDescription base = command(null, "base");
            command(base, "dup", "dupAlias");
            command(base, "dup", "dupAlias", "other");

            // then
            assertThat(warnings, hasSize(1));
            assertThat(warnings.get(0), containsString("dup"));
            assertThat(warnings.get(0), containsString("dupAlias"));
            assertThat(warnings.get(0), not(containsString("other")));
        } finally {
            logger.removeHandler(handler);
            ConsoleLogger.initialize(null, null);
        }
    }

    @Test
    void shouldDispatchDuplicateLabelToFirstRegisteredCommand() {
        // given
        CommandDescription base = command(null, "base");
        CommandDescription first = command(base, "dup", "firstAlias");
        // Simulate a third-party tree that carries a conflicting child despite the registration guard.
        CommandDescription second = CommandDescription.builder()
            .parent(base)
            .labels("dup", "secondAlias")
            .description("description")
            .detailedDescription("Detailed description.")
            .executableCommand(TestLoginCommand.class)
            .build();
        base.getChildren().add(second);
        CommandInitializer initializer = mock(CommandInitializer.class);
        when(initializer.getCommands()).thenReturn(Collections.singletonList(base));
        CommandMapper mapper = new CommandMapper(initializer, null);

        // when
        FoundCommandResult result = mapper.mapPartsToCommand(null, asList("base", "DUP"));

        // then
        assertThat(result.getResultStatus(), equalTo(FoundResultStatus.SUCCESS));
        assertThat(result.getCommandDescription(), equalTo(first));
        assertThat(result.getLabels(), contains("base", "DUP"));
    }
}
