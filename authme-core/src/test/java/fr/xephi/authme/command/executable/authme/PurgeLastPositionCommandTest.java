package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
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

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToRunTaskOptionallyAsync;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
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
    private PlayerCache playerCache;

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
        PlayerAuth auth = authWithPosition(player);
        given(dataSource.getAuth(player.toLowerCase(Locale.ROOT))).willReturn(auth);
        given(dataSource.updateQuitLoc(any(PlayerAuth.class))).willReturn(true);

        // when
        command.executeCommand(sender, isCommandSender
            ? Collections.emptyList()
            : Collections.singletonList(player));

        // then
        verify(dataSource).getAuth(player.toLowerCase(Locale.ROOT));
        verifyPositionWasReset(auth);
        verify(playerCache).updatePlayerIfPresent(auth);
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
        PlayerAuth auth1 = authWithPosition("bobby");
        PlayerAuth auth2 = authWithPosition("carol");
        given(dataSource.getAllAuths()).willReturn(Arrays.asList(auth1, auth2));
        given(dataSource.updateQuitLoc(any(PlayerAuth.class))).willReturn(true);

        // when
        command.executeCommand(sender, Collections.singletonList("*"));

        // then
        verify(dataSource).getAllAuths();
        verifyPositionWasReset(auth1);
        verifyPositionWasReset(auth2);
        verify(sender).sendMessage(argThat(containsString("last position locations are now reset")));
    }

    @Test
    void shouldNotTouchAuthWhenWriteFails() {
        // given
        String player = "bobby";
        PlayerAuth auth = authWithPosition(player);
        given(dataSource.getAuth(player)).willReturn(auth);
        given(dataSource.updateQuitLoc(any(PlayerAuth.class))).willReturn(false);

        // when
        command.executeCommand(sender, Collections.singletonList(player));

        // then
        assertThat(auth.getQuitLocX(), equalTo(12d));
        assertThat(auth.getQuitLocY(), equalTo(34d));
        assertThat(auth.getQuitLocZ(), equalTo(56d));
        assertThat(auth.getWorld(), equalTo("nether"));
        verify(playerCache, never()).updatePlayerIfPresent(any(PlayerAuth.class));
    }

    private static PlayerAuth authWithPosition(String name) {
        return PlayerAuth.builder().name(name)
            .locX(12d).locY(34d).locZ(56d).locWorld("nether")
            .build();
    }

    private static void verifyPositionWasReset(PlayerAuth auth) {
        assertThat(auth.getQuitLocX(), equalTo(0d));
        assertThat(auth.getQuitLocY(), equalTo(0d));
        assertThat(auth.getQuitLocZ(), equalTo(0d));
        assertThat(auth.getWorld(), equalTo("world"));
    }
}
