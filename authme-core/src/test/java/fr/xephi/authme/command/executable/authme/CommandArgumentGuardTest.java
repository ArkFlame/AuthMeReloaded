package fr.xephi.authme.command.executable.authme;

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
        CommandSender sender = mock(CommandSender.class);

        getIpCommand.executeCommand(sender, Collections.emptyList());

        verify(commonService).send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
        verifyNoInteractions(dataSource, bukkitService);
    }

    @Test
    void shouldRejectBlankPlayerNameInGetIpCommand() {
        CommandSender sender = mock(CommandSender.class);

        getIpCommand.executeCommand(sender, Collections.singletonList("  "));

        verify(commonService).send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
        verifyNoInteractions(dataSource, bukkitService);
    }

    @Test
    void shouldRejectMissingPasswordInChangePasswordAdminCommand() {
        CommandSender sender = mock(CommandSender.class);

        changePasswordAdminCommand.executeCommand(sender, Collections.singletonList("player"));

        verify(commonService).send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
        verifyNoInteractions(validationService, management);
    }

    @Test
    void shouldRejectBlankNameInChangePasswordAdminCommand() {
        CommandSender sender = mock(CommandSender.class);

        changePasswordAdminCommand.executeCommand(sender, Arrays.asList("  ", "password"));

        verify(commonService).send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
        verifyNoInteractions(validationService, management);
    }

    @Test
    void shouldRejectMissingPasswordInRegisterAdminCommand() {
        CommandSender sender = mock(CommandSender.class);

        registerAdminCommand.executeCommand(sender, Collections.singletonList("player"));

        verify(commonService).send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
        verifyNoInteractions(validationService, dataSource, bukkitService);
    }

    @Test
    void shouldRejectMissingNameInUnregisterAdminCommand() {
        CommandSender sender = mock(CommandSender.class);

        unregisterAdminCommand.executeCommand(sender, Collections.emptyList());

        verify(commonService).send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
        verifyNoInteractions(dataSource, bukkitService, management);
    }

    @Test
    void shouldRejectBlankEmailInSetEmailCommand() {
        CommandSender sender = mock(CommandSender.class);

        setEmailCommand.executeCommand(sender, Arrays.asList("player", " "));

        verify(commonService).send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
        verifyNoInteractions(validationService, dataSource, bukkitService);
    }

    @Test
    void shouldRejectMissingDaysInPurgeCommand() {
        CommandSender sender = mock(CommandSender.class);

        purgeCommand.executeCommand(sender, Collections.emptyList());

        verifyNoInteractions(purgeService);
    }
}
