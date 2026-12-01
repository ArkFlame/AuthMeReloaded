package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.command.ExecutableCommand;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.service.BukkitService;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;

import java.util.Collections;

import static fr.xephi.authme.command.CommandTestFixtures.runTasksImmediately;
import static fr.xephi.authme.command.CommandTestFixtures.mockSender;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.verify;

/** Shared tests for admin commands that look up a user's two-factor authentication status. */
abstract class AbstractTotpAdminCommandTest {

    @Mock
    protected DataSource dataSource;
    @Mock
    protected Messages messages;
    @Mock
    protected BukkitService bukkitService;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void configureBukkitService() {
        runTasksImmediately(bukkitService);
    }

    @ParameterizedTest
    @CsvSource({"user, user", "MiXeD, mixed"})
    void shouldNormalizeNameForDatabaseLookup(String input, String expectedLookup) {
        CommandSender sender = mockSender();
        getCommand().executeCommand(sender, Collections.singletonList(input));

        verify(messages).send(sender, MessageKey.UNKNOWN_USER);
        verify(dataSource, only()).getAuth(expectedLookup);
    }

    /** @return the command under test */
    protected abstract ExecutableCommand getCommand();
}
