package fr.xephi.authme.command.executable.premium;

import fr.xephi.authme.command.ExecutableCommand;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.service.PremiumService;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Collections;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Tests for the player-facing premium mode commands.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
class PremiumModeCommandTest {

    @InjectMocks
    private PremiumCommand premiumCommand;

    @InjectMocks
    private FreemiumCommand freemiumCommand;

    @Mock
    private PremiumService premiumService;

    @Mock
    private Messages messages;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldTogglePremiumMode(boolean premium) {
        // given
        Player player = mockPlayerWithName(premium ? "PremiumPlayer" : "FreemiumPlayer");

        // when
        ExecutableCommand command = premium ? premiumCommand : freemiumCommand;
        command.executeCommand(player, Collections.emptyList());

        // then
        if (premium) {
            verify(premiumService).enablePremium(player);
        } else {
            verify(premiumService).disablePremium(player);
        }
        verifyNoInteractions(messages);
    }

    @Test
    void shouldRejectNonPlayerSender() {
        // given
        CommandSender sender = mock(BlockCommandSender.class);

        // when
        premiumCommand.executeCommand(sender, Collections.emptyList());
        freemiumCommand.executeCommand(sender, Collections.emptyList());

        // then
        verifyNoInteractions(premiumService);
        verify(messages, times(2)).send(sender, MessageKey.PLAYER_COMMAND_ONLY);
    }

    @Test
    void shouldDefineArgumentMismatchMessage() {
        // given / when / then
        assertThat(premiumCommand.getArgumentsMismatchMessage(), equalTo(MessageKey.UNKNOWN_COMMAND));
        assertThat(freemiumCommand.getArgumentsMismatchMessage(), equalTo(MessageKey.UNKNOWN_COMMAND));
    }
}
