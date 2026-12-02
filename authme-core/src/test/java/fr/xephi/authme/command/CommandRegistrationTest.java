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

import static fr.xephi.authme.command.TestCommandsUtil.createTestCommand;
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

    @Test
    void shouldKeepFirstCommandForDuplicateLabel() {
        // given / when
        CommandDescription base = createTestCommand(null, "base");
        CommandDescription first = createTestCommand(base, "dup", "firstAlias");
        CommandDescription rejected = createTestCommand(base, "DUP", "secondAlias");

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
        CommandDescription firstBase = createTestCommand(null, "first");
        CommandDescription secondBase = createTestCommand(null, "second");
        CommandDescription firstChild = createTestCommand(firstBase, "shared");
        CommandDescription secondChild = createTestCommand(secondBase, "shared");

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
            CommandDescription base = createTestCommand(null, "base");
            createTestCommand(base, "dup", "dupAlias");
            createTestCommand(base, "dup", "dupAlias", "other");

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
        CommandDescription base = createTestCommand(null, "base");
        CommandDescription first = createTestCommand(base, "dup", "firstAlias");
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
