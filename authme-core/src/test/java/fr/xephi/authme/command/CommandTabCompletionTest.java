package fr.xephi.authme.command;

import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.permission.PlayerPermission;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Focused tests for case-insensitive, permission-aware tab completion and for duplicate/unknown label handling.
 */
@ExtendWith(MockitoExtension.class)
class CommandTabCompletionTest {

    private static List<CommandDescription> commands;

    private CommandMapper mapper;

    @Mock
    private CommandInitializer commandInitializer;
    @Mock
    private PermissionsManager permissionsManager;
    @Mock
    private CommandSender sender;

    @BeforeEach
    void setUp() {
        commands = TestCommandsUtil.generateCommands();
        given(commandInitializer.getCommands()).willReturn(commands);
        mapper = new CommandMapper(commandInitializer, permissionsManager);
    }

    @Test
    void shouldSuggestBaseLabelsInRegistrationOrder() {
        assertThat(mapper.getTabCompletions(null, emptyList()),
            contains("authme", "email", "unregister", "unreg"));
    }

    @Test
    void shouldSuggestBaseLabelsCaseInsensitively() {
        assertThat(mapper.getTabCompletions(null, singletonList("AUTH")), contains("authme"));
        assertThat(mapper.getTabCompletions(null, singletonList("authme:UNR")),
            contains("unregister", "unreg"));
    }

    @Test
    void shouldSuggestChildLabelsCaseInsensitively() {
        assertThat(mapper.getTabCompletions(null, asList("AuthMe", "R")),
            contains("register", "reg", "r"));
        assertThat(mapper.getTabCompletions(null, asList("authme", "LO")), contains("login"));
    }

    @Test
    void shouldOmitSuggestionsForUnknownOrOverlongInput() {
        assertThat(mapper.getTabCompletions(null, asList("bogus", "r")), empty());
        assertThat(mapper.getTabCompletions(null, asList("authme", "login", "argument")), empty());
        assertThat(mapper.getTabCompletions(null, asList("", "")), empty());
    }

    @Test
    void shouldFilterSuggestionsByPermission() {
        given(permissionsManager.hasPermission(eq(sender), eq(PlayerPermission.LOGIN))).willReturn(false);

        assertThat(mapper.getTabCompletions(sender, asList("authme", "lo")), empty());

        given(permissionsManager.hasPermission(eq(sender), eq(PlayerPermission.LOGIN))).willReturn(true);
        assertThat(mapper.getTabCompletions(sender, asList("authme", "lo")), contains("login"));
    }

    @Test
    void shouldSuggestFirstRegisteredLabelOnlyForDuplicateAlias() {
        CommandDescription base = command(null, "base");
        command(base, "dup", "firstAlias");
        CommandDescription duplicate = CommandDescription.builder()
            .parent(base)
            .labels("DUP", "secondAlias")
            .description("description")
            .detailedDescription("Detailed description.")
            .executableCommand(TestCommandsUtil.TestLoginCommand.class)
            .build();
        base.getChildren().add(duplicate);
        CommandInitializer initializer = mock(CommandInitializer.class);
        when(initializer.getCommands()).thenReturn(singletonList(base));
        CommandMapper localMapper = new CommandMapper(initializer, permissionsManager);

        assertThat(localMapper.getTabCompletions(null, asList("base", "dUP")), contains("dup"));
        FoundCommandResult result = localMapper.mapPartsToCommand(null, asList("base", "DUP"));
        assertThat(result.getResultStatus(), equalTo(FoundResultStatus.SUCCESS));
        assertThat(result.getCommandDescription().getLabels(), contains("dup", "firstAlias"));
    }

    @Test
    void shouldHandleUnknownBaseAndMissingLabelsWithoutExceptions() {
        assertThat(mapper.mapPartsToCommand(null, singletonList("does-not-exist")).getResultStatus(),
            equalTo(FoundResultStatus.MISSING_BASE_COMMAND));

        CommandDescription base = command(null, "base");
        CommandDescription noLabels = mock(CommandDescription.class);
        given(noLabels.getLabels()).willReturn(Collections.emptyList());
        given(noLabels.getLabelCount()).willReturn(0);
        base.getChildren().add(noLabels);
        CommandInitializer initializer = mock(CommandInitializer.class);
        when(initializer.getCommands()).thenReturn(singletonList(base));
        CommandMapper localMapper = new CommandMapper(initializer, null);

        FoundCommandResult result = localMapper.mapPartsToCommand(null, asList("base", "whatever"));
        assertThat(result.getResultStatus(), equalTo(FoundResultStatus.UNKNOWN_LABEL));
        assertThat(result.getLabels(), empty());
    }

    private static CommandDescription command(CommandDescription parent, String... labels) {
        return CommandDescription.builder()
            .parent(parent)
            .labels(labels)
            .description("description")
            .detailedDescription("Detailed description.")
            .executableCommand(TestCommandsUtil.TestLoginCommand.class)
            .register();
    }
}
