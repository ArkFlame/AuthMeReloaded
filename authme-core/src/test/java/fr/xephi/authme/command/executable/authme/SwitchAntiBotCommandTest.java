package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.command.CommandMapper;
import fr.xephi.authme.command.FoundCommandResult;
import fr.xephi.authme.command.help.HelpProvider;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.service.AntiBotService;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static fr.xephi.authme.command.CommandTestFixtures.mockSender;
import static java.util.Arrays.asList;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link SwitchAntiBotCommand}.
 */
@ExtendWith(MockitoExtension.class)
class SwitchAntiBotCommandTest {

    @InjectMocks
    private SwitchAntiBotCommand command;

    @Mock
    private AntiBotService antiBot;

    @Mock
    private CommandMapper commandMapper;

    @Mock
    private HelpProvider helpProvider;

    @Mock
    private Messages messages;

    @Test
    void shouldReturnAntiBotState() {
        given(antiBot.getAntiBotStatus()).willReturn(AntiBotService.AntiBotStatus.ACTIVE);
        CommandSender sender = mockSender();

        command.executeCommand(sender, Collections.emptyList());

        verify(messages).send(sender, MessageKey.ANTIBOT_STATUS, "ACTIVE");
    }

    @ParameterizedTest
    @CsvSource({"on, true, ANTIBOT_OVERRIDE_ENABLED", "Off, false, ANTIBOT_OVERRIDE_DISABLED"})
    void shouldOverrideAntiBotState(String input, boolean expectedStatus, MessageKey expectedMessage) {
        CommandSender sender = mockSender();

        command.executeCommand(sender, Collections.singletonList(input));

        verify(antiBot).overrideAntiBotStatus(expectedStatus);
        verify(messages).send(sender, expectedMessage);
    }

    @Test
    void shouldShowHelpForUnknownState() {
        CommandSender sender = mockSender();
        FoundCommandResult foundCommandResult = mock(FoundCommandResult.class);
        given(commandMapper.mapPartsToCommand(sender, asList("authme", "antibot"))).willReturn(foundCommandResult);

        command.executeCommand(sender, Collections.singletonList("wrong"));

        verify(antiBot, never()).overrideAntiBotStatus(anyBoolean());
        verify(messages).send(sender, MessageKey.ANTIBOT_INVALID_MODE);
        verify(helpProvider).outputHelp(sender, foundCommandResult, HelpProvider.SHOW_ARGUMENTS);
        verify(messages).send(sender, MessageKey.COMMAND_DETAILED_HELP, "authme help antibot");
    }

}
