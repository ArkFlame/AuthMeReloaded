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
import fr.xephi.authme.security.totp.GenerateTotpService;
import fr.xephi.authme.security.totp.TotpAuthenticator;
import fr.xephi.authme.security.totp.TotpAuthenticator.TotpGenerationResult;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import java.util.Collections;

import static fr.xephi.authme.command.CommandTestFixtures.runTasksImmediately;
import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link ConfirmTotpCommand}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
public class ConfirmTotpCommandTest {

    private static final String PLAYER_NAME = "George";

    @InjectMocks
    private ConfirmTotpCommand command;

    @Mock
    private GenerateTotpService generateTotpService;
    @Mock
    private TotpAuthenticator totpAuthenticator;
    @Mock
    private DataSource dataSource;
    @Mock
    private PlayerCache playerCache;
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

    @Test
    public void shouldAddTotpCodeToUserAfterSuccessfulConfirmation() {
        // given
        Player player = mockPlayerWithName(PLAYER_NAME);
        PlayerAuth auth = PlayerAuth.builder().name(PLAYER_NAME).build();
        given(playerCache.getAuth(PLAYER_NAME)).willReturn(auth);
        String generatedTotpKey = "totp-key";
        given(generateTotpService.getGeneratedTotpKey(player)).willReturn(new TotpGenerationResult(generatedTotpKey, "url-not-relevant"));
        String totpCode = "954321";
        given(totpAuthenticator.isValidCode(generatedTotpKey, totpCode)).willReturn(true);
        given(dataSource.enableTotpKey(anyString(), anyString())).willReturn(true);

        // when
        command.runCommand(player, Collections.singletonList(totpCode));

        // then
        verify(generateTotpService, times(1)).getGeneratedTotpKey(player);
        verify(totpAuthenticator).isValidCode(generatedTotpKey, totpCode);
        verify(generateTotpService).removeGenerateTotpKey(player);
        verify(dataSource).enableTotpKey(PLAYER_NAME, generatedTotpKey);
        ArgumentCaptor<PlayerAuth> cachedAuth = ArgumentCaptor.forClass(PlayerAuth.class);
        verify(playerCache).updatePlayerIfPresent(cachedAuth.capture());
        verify(messages).send(player, MessageKey.TWO_FACTOR_ENABLE_SUCCESS);
        assertThat(cachedAuth.getValue().getTotpKey(), equalTo(generatedTotpKey));
        assertThat(auth.getTotpKey(), nullValue());
    }

    @Test
    public void shouldKeepPendingKeyAfterFirstWrongCode() {
        // given
        Player player = mockPlayerWithName(PLAYER_NAME);
        PlayerAuth auth = PlayerAuth.builder().name(PLAYER_NAME).build();
        given(playerCache.getAuth(PLAYER_NAME)).willReturn(auth);
        given(generateTotpService.getGeneratedTotpKey(player))
            .willReturn(new TotpGenerationResult("totp-key", "url-not-relevant"));
        given(totpAuthenticator.isValidCode("totp-key", "000000")).willReturn(false);
        given(generateTotpService.recordFailedConfirmation(player)).willReturn(false);

        // when
        command.runCommand(player, Collections.singletonList("000000"));

        // then
        verify(messages).send(player, MessageKey.TWO_FACTOR_ENABLE_ERROR_WRONG_CODE);
        verify(messages, never()).send(player, MessageKey.TWO_FACTOR_ENABLE_ERROR_NO_CODE);
        verify(generateTotpService, never()).removeGenerateTotpKey(any(Player.class));
        verify(dataSource, never()).enableTotpKey(anyString(), anyString());
    }

    @Test
    public void shouldDiscardPendingKeyWhenAttemptLimitIsReached() {
        // given
        Player player = mockPlayerWithName(PLAYER_NAME);
        PlayerAuth auth = PlayerAuth.builder().name(PLAYER_NAME).build();
        given(playerCache.getAuth(PLAYER_NAME)).willReturn(auth);
        given(generateTotpService.getGeneratedTotpKey(player))
            .willReturn(new TotpGenerationResult("totp-key", "url-not-relevant"));
        given(totpAuthenticator.isValidCode("totp-key", "000000")).willReturn(false);
        given(generateTotpService.recordFailedConfirmation(player)).willReturn(true);

        // when
        command.runCommand(player, Collections.singletonList("000000"));

        // then
        verify(generateTotpService, times(1)).recordFailedConfirmation(player);
        verify(messages).send(player, MessageKey.TWO_FACTOR_ENABLE_ERROR_NO_CODE);
        verify(dataSource, never()).enableTotpKey(anyString(), anyString());
    }

    @Test
    public void shouldNotCacheTotpKeyWhenPersistFails() {
        // given
        Player player = mockPlayerWithName(PLAYER_NAME);
        PlayerAuth auth = PlayerAuth.builder().name(PLAYER_NAME).build();
        given(playerCache.getAuth(PLAYER_NAME)).willReturn(auth);
        String generatedTotpKey = "totp-key";
        given(generateTotpService.getGeneratedTotpKey(player))
            .willReturn(new TotpGenerationResult(generatedTotpKey, "url-not-relevant"));
        String totpCode = "954321";
        given(totpAuthenticator.isValidCode(generatedTotpKey, totpCode)).willReturn(true);
        given(dataSource.enableTotpKey(PLAYER_NAME, generatedTotpKey)).willReturn(false);

        // when
        command.runCommand(player, Collections.singletonList(totpCode));

        // then
        assertThat(auth.getTotpKey(), nullValue());
        verify(playerCache, never()).updatePlayerIfPresent(any(PlayerAuth.class));
        verify(generateTotpService, never()).removeGenerateTotpKey(any(Player.class));
        verify(messages).send(player, MessageKey.ERROR);
    }

    @Test
    public void shouldHandleWrongTotpCode() {
        // given
        Player player = mockPlayerWithName(PLAYER_NAME);
        PlayerAuth auth = PlayerAuth.builder().name(PLAYER_NAME).build();
        given(playerCache.getAuth(PLAYER_NAME)).willReturn(auth);
        given(generateTotpService.getGeneratedTotpKey(player)).willReturn(new TotpGenerationResult("totp-key", "url-not-relevant"));
        String totpCode = "754321";
        given(totpAuthenticator.isValidCode("totp-key", totpCode)).willReturn(false);

        // when
        command.runCommand(player, Collections.singletonList(totpCode));

        // then
        verify(generateTotpService, times(1)).getGeneratedTotpKey(player);
        verify(totpAuthenticator).isValidCode("totp-key", totpCode);
        verify(generateTotpService, never()).removeGenerateTotpKey(any(Player.class));
        verify(playerCache, only()).getAuth(PLAYER_NAME);
        verify(messages).send(player, MessageKey.TWO_FACTOR_ENABLE_ERROR_WRONG_CODE);
        verifyNoInteractions(dataSource);
    }

    @Test
    public void shouldHandleMissingTotpKey() {
        // given
        Player player = mockPlayerWithName(PLAYER_NAME);
        PlayerAuth auth = PlayerAuth.builder().name(PLAYER_NAME).build();
        given(playerCache.getAuth(PLAYER_NAME)).willReturn(auth);
        given(generateTotpService.getGeneratedTotpKey(player)).willReturn(null);

        // when
        command.runCommand(player, Collections.singletonList("871634"));

        // then
        verify(generateTotpService, only()).getGeneratedTotpKey(player);
        verify(playerCache, only()).getAuth(PLAYER_NAME);
        verify(messages).send(player, MessageKey.TWO_FACTOR_ENABLE_ERROR_NO_CODE);
        verifyNoInteractions(dataSource);
    }

    @Test
    public void shouldStopForAlreadyExistingTotpKeyOnAccount() {
        // given
        Player player = mockPlayerWithName(PLAYER_NAME);
        PlayerAuth auth = PlayerAuth.builder().name(PLAYER_NAME).totpKey("A987234").build();
        given(playerCache.getAuth(PLAYER_NAME)).willReturn(auth);

        // when
        command.runCommand(player, Collections.singletonList("871634"));

        // then
        verify(playerCache, only()).getAuth(PLAYER_NAME);
        verifyNoInteractions(generateTotpService, dataSource);
        verify(messages).send(player, MessageKey.TWO_FACTOR_ALREADY_ENABLED);
    }

    @Test
    public void shouldHandleMissingAuthAccount() {
        // given
        Player player = mockPlayerWithName(PLAYER_NAME);
        given(playerCache.getAuth(PLAYER_NAME)).willReturn(null);

        // when
        command.runCommand(player, Collections.singletonList("984685"));

        // then
        verify(playerCache, only()).getAuth(PLAYER_NAME);
        verifyNoInteractions(generateTotpService, dataSource);
        verify(messages).send(player, MessageKey.NOT_LOGGED_IN);
    }
}


