package fr.xephi.authme.command.executable.authme;

import ch.jalu.datasourcecolumns.data.DataSourceValueImpl;
import org.junit.jupiter.api.BeforeEach;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.CommonService;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.Locale;

import static fr.xephi.authme.command.CommandTestFixtures.runTasksImmediately;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link GetEmailCommand}.
 */
@ExtendWith(MockitoExtension.class)
class GetEmailCommandTest {

    @InjectMocks
    private GetEmailCommand command;

    @BeforeEach
    void configureBukkitService() {
        runTasksImmediately(bukkitService);
    }

    @Mock
    private BukkitService bukkitService;

    @Mock
    private DataSource dataSource;

    @Mock
    private CommonService service;

    @Mock
    private CommandSender sender;

    @Test
    void shouldReportUnknownUser() {
        // given
        String user = "myTestUser";
        given(dataSource.getEmail(user.toLowerCase(Locale.ROOT))).willReturn(DataSourceValueImpl.unknownRow());

        // when
        command.executeCommand(sender, Collections.singletonList(user));

        // then
        verify(service).send(sender, MessageKey.UNKNOWN_USER);
    }

    @Test
    void shouldReturnEmail() {
        // given
        String user = "userToView";
        String email = "user.email@example.org";
        given(dataSource.getEmail(user.toLowerCase(Locale.ROOT))).willReturn(DataSourceValueImpl.of(email));

        // when
        command.executeCommand(sender, Collections.singletonList(user));

        // then
        verify(dataSource).getEmail(user.toLowerCase(Locale.ROOT));
        verify(service).send(eq(sender), eq(MessageKey.ADMIN_EMAIL_SHOW), eq(user), eq(email));
    }

    @Test
    void shouldReportMissingEmail() {
        // given
        String user = "userWithoutEmail";
        given(dataSource.getEmail(user.toLowerCase(Locale.ROOT))).willReturn(DataSourceValueImpl.of(null));

        // when
        command.executeCommand(sender, Collections.singletonList(user));

        // then
        verify(service).send(sender, MessageKey.SHOW_NO_EMAIL);
    }
}
