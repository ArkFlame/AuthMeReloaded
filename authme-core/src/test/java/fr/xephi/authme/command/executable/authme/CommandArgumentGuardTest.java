package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.command.ExecutableCommand;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.process.Management;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.task.purge.PurgeService;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Regression tests for missing and blank arguments in admin commands.
 */
@ExtendWith(MockitoExtension.class)
class CommandArgumentGuardTest {

    @Mock
    private CommonService commonService;
    @Mock
    private DataSource dataSource;
    @Mock
    private BukkitService bukkitService;
    @Mock
    private ValidationService validationService;
    @Mock
    private Management management;
    @Mock
    private PurgeService purgeService;

    @InjectMocks
    private GetIpCommand getIpCommand;
    @InjectMocks
    private ChangePasswordAdminCommand changePasswordAdminCommand;
    @InjectMocks
    private RegisterAdminCommand registerAdminCommand;
    @InjectMocks
    private UnregisterAdminCommand unregisterAdminCommand;
    @InjectMocks
    private SetEmailCommand setEmailCommand;
    @InjectMocks
    private PurgeCommand purgeCommand;

    @Test
    void shouldRejectMissingPlayerNameInGetIpCommand() {
        assertRejected(getIpCommand, Collections.emptyList(), dataSource, bukkitService);
    }

    @Test
    void shouldRejectBlankPlayerNameInGetIpCommand() {
        assertRejected(getIpCommand, Collections.singletonList("  "), dataSource, bukkitService);
    }

    @Test
    void shouldRejectMissingPasswordInChangePasswordAdminCommand() {
        assertRejected(changePasswordAdminCommand, Collections.singletonList("player"),
            validationService, management);
    }

    @Test
    void shouldRejectBlankNameInChangePasswordAdminCommand() {
        assertRejected(changePasswordAdminCommand, Arrays.asList("  ", "password"),
            validationService, management);
    }

    @Test
    void shouldRejectMissingPasswordInRegisterAdminCommand() {
        assertRejected(registerAdminCommand, Collections.singletonList("player"),
            validationService, dataSource, bukkitService);
    }

    @Test
    void shouldRejectMissingNameInUnregisterAdminCommand() {
        assertRejected(unregisterAdminCommand, Collections.emptyList(),
            dataSource, bukkitService, management);
    }

    @Test
    void shouldRejectBlankEmailInSetEmailCommand() {
        assertRejected(setEmailCommand, Arrays.asList("player", " "),
            validationService, dataSource, bukkitService);
    }

    @Test
    void shouldRejectMissingDaysInPurgeCommand() {
        CommandSender sender = mock(CommandSender.class);

        purgeCommand.executeCommand(sender, Collections.emptyList());

        verifyNoInteractions(purgeService);
    }

    private void assertRejected(ExecutableCommand command, List<String> arguments, Object... untouched) {
        CommandSender sender = mock(CommandSender.class);
        command.executeCommand(sender, arguments);
        verify(commonService).send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
        verifyNoInteractions(untouched);
    }
}
