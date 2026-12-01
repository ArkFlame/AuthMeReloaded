package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.command.ExecutableCommand;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.message.MessageKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Collections;

import static fr.xephi.authme.command.CommandTestFixtures.mockSender;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.verify;
import static org.mockito.hamcrest.MockitoHamcrest.argThat;

/**
 * Test for {@link TotpDisableAdminCommand}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TotpDisableAdminCommandTest extends AbstractTotpAdminCommandTest {

    @InjectMocks
    private TotpDisableAdminCommand command;

    @Override
    protected ExecutableCommand getCommand() {
        return command;
    }

    @org.junit.jupiter.api.BeforeEach
    void configureSyncScheduling() {
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);
    }

    @Test
    void shouldHandleUserWithNoTotpEnabled() {
        given(dataSource.getAuth("billy")).willReturn(auth("Billy", null));

        CommandSender sender = executeFor("Billy");

        verify(sender).sendMessage(argThat(containsString("'Billy' does not have two-factor auth enabled")));
        verify(dataSource, only()).getAuth("billy");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldHandleRemovalResult(boolean removed) {
        given(dataSource.getAuth("bobby")).willReturn(auth("Bobby", "56484998"));
        given(dataSource.removeTotpKey("bobby")).willReturn(removed);
        Player player = null;
        if (removed) {
            player = mock(Player.class);
            given(bukkitService.getPlayerExact("Bobby")).willReturn(player);
        }

        CommandSender sender = executeFor("Bobby");

        if (removed) {
            verify(sender).sendMessage(argThat(containsString("Disabled two-factor authentication successfully")));
            verify(bukkitService).scheduleSyncTaskFromOptionallyAsyncTask(eq(player), any(Runnable.class));
            verify(messages).send(player, MessageKey.TWO_FACTOR_REMOVED_SUCCESS);
        } else {
            verify(messages).send(sender, MessageKey.ERROR);
        }
    }

    private static PlayerAuth auth(String name, String totpKey) {
        return PlayerAuth.builder().name(name).totpKey(totpKey).build();
    }

    private CommandSender executeFor(String name) {
        CommandSender sender = mockSender();
        command.executeCommand(sender, Collections.singletonList(name));
        return sender;
    }
}
