package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.bungeecord.BungeeSender;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import static org.hamcrest.Matchers.containsString;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToRunTaskOptionallyAsync;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.hamcrest.MockitoHamcrest.argThat;

/**
 * Test for {@link PurgeLastPositionCommand}.
 */
@ExtendWith(MockitoExtension.class)
class PurgeLastPositionCommandTest {

    @InjectMocks
    private PurgeLastPositionCommand command;

    @Mock
    private DataSource dataSource;

    @Mock
    private CommonService service;

    @Mock
    private BungeeSender bungeeSender;

    @Mock
    private CommandSender sender;

    @Mock
    private BukkitService bukkitService;

    @BeforeEach
    void runTasksImmediately() {
        setBukkitServiceToRunTaskOptionallyAsync(bukkitService);
    }

    @ParameterizedTest
    @CsvSource({
        "false, last position location is now reset",
        "true, position location is now reset"
    })
    void shouldPurgeLastPosition(boolean isCommandSender, String expectedMessage) {
        // given
        String player = "_Bobby";
        if (isCommandSender) {
            given(sender.getName()).willReturn(player);
        }
        PlayerAuth auth = mock(PlayerAuth.class);
        given(dataSource.getAuth(player.toLowerCase(Locale.ROOT))).willReturn(auth);

        // when
        command.executeCommand(sender, isCommandSender
            ? Collections.emptyList()
            : Collections.singletonList(player));

        // then
        verify(dataSource).getAuth(player.toLowerCase(Locale.ROOT));
        verifyPositionWasReset(auth);
        verify(sender).sendMessage(argThat(containsString(expectedMessage)));
    }

    @Test
    void shouldHandleNonExistentUser() {
        // given
        String name = "invalidPlayer";

        // when
        command.executeCommand(sender, Collections.singletonList(name));

        // then
        verify(dataSource).getAuth(name.toLowerCase(Locale.ROOT));
        verify(service).send(sender, MessageKey.UNKNOWN_USER);
    }

    @Test
    void shouldResetAllLastPositions() {
        // given
        PlayerAuth auth1 = mock(PlayerAuth.class);
        PlayerAuth auth2 = mock(PlayerAuth.class);
        PlayerAuth auth3 = mock(PlayerAuth.class);
        given(dataSource.getAllAuths()).willReturn(Arrays.asList(auth1, auth2, auth3));

        // when
        command.executeCommand(sender, Collections.singletonList("*"));

        // then
        verify(dataSource).getAllAuths();
        verifyPositionWasReset(auth1);
        verifyPositionWasReset(auth2);
        verifyPositionWasReset(auth3);
        verify(sender).sendMessage(argThat(containsString("last position locations are now reset")));
    }

    private static void verifyPositionWasReset(PlayerAuth auth) {
        verify(auth).setQuitLocX(0);
        verify(auth).setQuitLocY(0);
        verify(auth).setQuitLocZ(0);
        verify(auth).setWorld("world");
    }
}
