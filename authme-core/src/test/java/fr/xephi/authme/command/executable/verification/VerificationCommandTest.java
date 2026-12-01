package fr.xephi.authme.command.executable.verification;

import org.mockito.quality.Strictness;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.VerificationCodeManager;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.CommonService;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import java.util.Collections;
import java.util.stream.Stream;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link VerificationCommand}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
public class VerificationCommandTest {

    @InjectMocks
    private VerificationCommand command;

    @Mock
    private CommonService commonService;

    @Mock
    private VerificationCodeManager codeManager;

    @BeforeAll
    public static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @Test
    public void shouldDetectIfMailHasASetup() {
        // given
        String name = "Alligator";
        Player player = mockPlayerWithName(name);
        given(codeManager.canSendMail()).willReturn(false);

        // when
        command.executeCommand(player, Collections.singletonList("code"));

        // then
        verify(commonService).send(player, MessageKey.INCOMPLETE_EMAIL_SETTINGS);
    }

    @Test
    public void shouldNotResolvePlayerNameWhenMailIsUnavailable() {
        // given
        String name = "NoMail";
        Player player = mockPlayerWithName(name);
        given(codeManager.canSendMail()).willReturn(false);

        // when
        command.executeCommand(player, Collections.singletonList("code"));

        // then
        verify(player, never()).getName();
        verify(commonService).send(player, MessageKey.INCOMPLETE_EMAIL_SETTINGS);
    }

    @ParameterizedTest(name = "code {0} valid={1}")
    @MethodSource("codeCases")
    public void shouldCheckVerificationCode(String code, boolean codeValid, MessageKey expectedMessage) {
        // given
        String name = "Duck";
        Player player = mockPlayerWithName(name);
        given(codeManager.canSendMail()).willReturn(true);
        given(codeManager.isVerificationRequired(player)).willReturn(true);
        given(codeManager.isCodeRequired(name)).willReturn(true);
        given(codeManager.checkCode(name, code)).willReturn(codeValid);

        // when
        command.executeCommand(player, Collections.singletonList(code));

        // then
        verify(codeManager).isVerificationRequired(player);
        verify(codeManager).isCodeRequired(name);
        verify(codeManager).checkCode(name, code);
        verify(commonService).send(player, expectedMessage);
    }

    private static Stream<Arguments> codeCases() {
        return Stream.of(
            Arguments.of("123932", true, MessageKey.VERIFICATION_CODE_VERIFIED),
            Arguments.of("98345222", false, MessageKey.INCORRECT_VERIFICATION_CODE));
    }

    @Test
    public void shouldRejectVerificationDueToExpiration() {
        // given
        String name = "Dog";
        String code = "131552";
        Player player = mockPlayerWithName(name);
        given(codeManager.canSendMail()).willReturn(true);
        given(codeManager.isVerificationRequired(player)).willReturn(true);
        given(codeManager.isCodeRequired(name)).willReturn(false);

        // when
        command.executeCommand(player, Collections.singletonList(code));

        // then
        verify(codeManager).isVerificationRequired(player);
        verify(codeManager).isCodeRequired(name);
        verify(commonService).send(player, MessageKey.VERIFICATION_CODE_EXPIRED);
    }

    @ParameterizedTest
    @MethodSource("emailCases")
    public void shouldRejectVerificationDueToEmailState(String name, String code, boolean hasEmail,
                                                        MessageKey expectedMessage, boolean sendAddEmailMessage) {
        // given
        Player player = mockPlayerWithName(name);
        given(codeManager.canSendMail()).willReturn(true);
        given(codeManager.isVerificationRequired(player)).willReturn(false);
        given(codeManager.hasEmail(name)).willReturn(hasEmail);

        // when
        command.executeCommand(player, Collections.singletonList(code));

        // then
        verify(codeManager).isVerificationRequired(player);
        verify(codeManager).hasEmail(name);
        verify(commonService).send(player, expectedMessage);
        if (sendAddEmailMessage) {
            verify(commonService).send(player, MessageKey.ADD_EMAIL_MESSAGE);
        }
    }

    private static Stream<Arguments> emailCases() {
        return Stream.of(
            Arguments.of("Cow", "973583", true, MessageKey.VERIFICATION_CODE_ALREADY_VERIFIED, false),
            Arguments.of("Frog", "774543", false, MessageKey.VERIFICATION_CODE_EMAIL_NEEDED, true));
    }

    @Test
    public void shouldDefineArgumentMismatchMessage() {
        // given / when / then
        assertThat(command.getArgumentsMismatchMessage(), equalTo(MessageKey.USAGE_VERIFICATION_CODE));
    }

}

