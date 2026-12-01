package fr.xephi.authme.command.executable.totp;

import org.mockito.quality.Strictness;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.BeforeEach;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.security.totp.TotpAuthenticator;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import static fr.xephi.authme.command.CommandTestFixtures.runTasksImmediately;
import static java.util.Collections.singletonList;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link RemoveTotpCommand}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
public class RemoveTotpCommandTest {

    @InjectMocks
    private RemoveTotpCommand command;

    @Mock
    private DataSource dataSource;
    @Mock
    private PlayerCache playerCache;
    @Mock
    private TotpAuthenticator totpAuthenticator;
    @Mock
    private Messages messages;
    @Mock
    private BukkitService bukkitService;

    @BeforeEach
    public void configureBukkitService() {
        runTasksImmediately(bukkitService);
    }

    @BeforeAll
    public static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void shouldHandleDatabaseResult(boolean keyRemoved) {
        // given
        String name = "aws";
        PlayerAuth auth = mockAuth(name, "some-totp-key");
        String inputCode = "93847";
        given(totpAuthenticator.checkCode(auth, inputCode)).willReturn(true);
        given(dataSource.removeTotpKey(name)).willReturn(keyRemoved);
        Player player = mockPlayerWithName(name);

        // when
        command.runCommand(player, singletonList(inputCode));

        // then
        verify(dataSource).removeTotpKey(name);
        if (keyRemoved) {
            verify(messages, only()).send(player, MessageKey.TWO_FACTOR_REMOVED_SUCCESS);
            ArgumentCaptor<PlayerAuth> cachedAuth = ArgumentCaptor.forClass(PlayerAuth.class);
            verify(playerCache).updatePlayerIfPresent(cachedAuth.capture());
            assertThat(cachedAuth.getValue().getTotpKey(), nullValue());
            // The shared instance is replaced, not mutated in place
            assertThat(auth.getTotpKey(), equalTo("some-totp-key"));
        } else {
            verify(messages, only()).send(player, MessageKey.ERROR);
            verify(playerCache, only()).getAuth(name);
            assertThat(auth.getTotpKey(), equalTo("some-totp-key"));
        }
    }

    @Test
    public void shouldHandleInvalidCode() {
        // given
        String name = "cesar";
        PlayerAuth auth = mockAuth(name, "some-totp-key");
        String inputCode = "93847";
        given(totpAuthenticator.checkCode(auth, inputCode)).willReturn(false);
        Player player = mockPlayerWithName(name);

        // when
        command.runCommand(player, singletonList(inputCode));

        // then
        verifyNoInteractions(dataSource);
        verify(messages, only()).send(player, MessageKey.TWO_FACTOR_INVALID_CODE);
        verify(playerCache, only()).getAuth(name);
    }

    @Test
    public void shouldHandleUserWithoutTotpKey() {
        // given
        String name = "cesar";
        PlayerAuth auth = mockAuth(name, null);
        Player player = mockPlayerWithName(name);

        // when
        command.runCommand(player, singletonList("654684"));

        // then
        verifyNoInteractions(dataSource, totpAuthenticator);
        verify(messages, only()).send(player, MessageKey.TWO_FACTOR_NOT_ENABLED_ERROR);
        verify(playerCache, only()).getAuth(name);
    }

    @Test
    public void shouldHandleNonLoggedInUser() {
        // given
        String name = "cesar";
        given(playerCache.getAuth(name)).willReturn(null);
        Player player = mockPlayerWithName(name);

        // when
        command.runCommand(player, singletonList("654684"));

        // then
        verifyNoInteractions(dataSource, totpAuthenticator);
        verify(messages, only()).send(player, MessageKey.NOT_LOGGED_IN);
        verify(playerCache, only()).getAuth(name);
    }

    private PlayerAuth mockAuth(String name, String totpKey) {
        PlayerAuth auth = PlayerAuth.builder().name(name).totpKey(totpKey).build();
        given(playerCache.getAuth(name)).willReturn(auth);
        return auth;
    }
}
