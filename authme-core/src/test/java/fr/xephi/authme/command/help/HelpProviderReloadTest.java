package fr.xephi.authme.command.help;

import fr.xephi.authme.command.CommandDescription;
import fr.xephi.authme.command.FoundCommandResult;
import fr.xephi.authme.command.FoundResultStatus;
import fr.xephi.authme.command.TestCommandsUtil;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.platform.BukkitCompatibilityAdapter;
import fr.xephi.authme.settings.Settings;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static fr.xephi.authme.command.TestCommandsUtil.removeColors;
import static fr.xephi.authme.command.help.HelpProvider.SHOW_COMMAND;
import static java.util.Arrays.asList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;

/**
 * Verifies that immutable help lines are reused until {@link HelpProvider#reload()} invalidates them.
 */
@ExtendWith(MockitoExtension.class)
class HelpProviderReloadTest {

    @Mock
    private PermissionsManager permissionsManager;
    @Mock
    private HelpMessagesService helpMessagesService;
    @Mock
    private Settings settings;
    @Mock
    private BukkitCompatibilityAdapter compatibilityAdapter;
    @Mock
    private CommandSender sender;

    private CommandDescription registerCommand;
    private HelpProvider helpProvider;
    private FoundCommandResult result;

    @BeforeEach
    void setUp() {
        List<CommandDescription> commands = TestCommandsUtil.generateCommands();
        registerCommand = TestCommandsUtil.getCommandWithLabel(commands, "authme", "register");
        result = new FoundCommandResult(registerCommand, asList("authme", "register"),
            Collections.emptyList(), 0.0, FoundResultStatus.SUCCESS);

        for (HelpSection section : HelpSection.values()) {
            lenient().when(helpMessagesService.getMessage(section)).thenReturn("Section " + section);
        }
        lenient().when(helpMessagesService.getMessage(eq(HelpMessage.HEADER), isNull())).thenReturn("Header");
        lenient().when(helpMessagesService.getMessage(eq(HelpSection.COMMAND), isNull())).thenReturn("Command");
        lenient().when(helpMessagesService.getMessage(HelpSection.COMMAND)).thenReturn("Command");
        lenient().when(helpMessagesService.buildLocalizedDescription(eq(registerCommand), isNull()))
            .thenReturn(registerCommand);
        helpProvider = new HelpProvider(permissionsManager, helpMessagesService, settings, compatibilityAdapter);
    }

    @Test
    void shouldReuseHelpLinesUntilReload() {
        outputHelp();
        assertThat(lines(), contains("Header", "Command: /authme register <password> <confirmation>"));

        lenient().when(helpMessagesService.getMessage(eq(HelpMessage.HEADER), isNull())).thenReturn("Updated header");
        lenient().when(helpMessagesService.getMessage(eq(HelpSection.COMMAND), isNull()))
            .thenReturn("Updated command");
        outputHelp();
        assertThat(lines(), contains("Header", "Command: /authme register <password> <confirmation>"));

        helpProvider.reload();
        outputHelp();
        assertThat(lines(), contains("Updated header", "Updated command: /authme register <password> <confirmation>"));
    }

    private void outputHelp() {
        clearInvocations(sender);
        helpProvider.outputHelp(sender, result, SHOW_COMMAND);
    }

    private List<String> lines() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(sender, atLeastOnce()).sendMessage(captor.capture());
        List<String> lines = new ArrayList<>(captor.getAllValues().size());
        for (String line : captor.getAllValues()) {
            lines.add(removeColors(line));
        }
        return lines;
    }
}
