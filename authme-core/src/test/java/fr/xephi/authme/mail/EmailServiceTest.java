package fr.xephi.authme.mail;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.activation.DataSource;
import javax.activation.FileDataSource;
import java.io.File;
import java.util.stream.Stream;

import static fr.xephi.authme.mail.MailTestFixtures.mockInitializedEmail;
import static fr.xephi.authme.mail.MailTestFixtures.capturedMessage;
import static fr.xephi.authme.mail.MailTestFixtures.stubPasswordMail;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link EmailService}.
 */
@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    private EmailService emailService;

    @Mock
    private Settings settings;
    @Mock
    private SendMailSsl sendMailSsl;
    @TempDir
    File dataFolder;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void initFieldsAndService() {
        emailService = new EmailService(dataFolder, settings, sendMailSsl);
    }

    @Test
    void shouldHaveAllInformation() {
        given(sendMailSsl.hasAllInformation()).willReturn(true);

        assertThat(emailService.hasAllInformation(), equalTo(true));
    }

    @ParameterizedTest
    @MethodSource("passwordMailCases")
    void shouldSendPasswordMail(String name, String newPass, String messageTemplate,
                                boolean sendResult, boolean expectedResult, String expectedMessage)
        throws EmailException {
        HtmlEmail email = stubPasswordMail(settings, sendMailSsl, messageTemplate, false, "serverName");
        given(sendMailSsl.sendEmail(anyString(), eq(email))).willReturn(sendResult);

        boolean result = emailService.sendPasswordMail(name, "user@example.com", newPass);

        assertThat(result, equalTo(expectedResult));
        verify(sendMailSsl).initializeMail("user@example.com");
        assertThat(capturedMessage(sendMailSsl, email), equalTo(expectedMessage));
    }

    private static Stream<Arguments> passwordMailCases() {
        return Stream.of(
            Arguments.of("Player", "new_password",
                "Hi <playername />, your new password for <servername /> is <generatedpass />",
                true, true, "Hi Player, your new password for serverName is new_password"),
            Arguments.of("bobby", "myPassw0rd",
                "Hi <playername />, your new pass is <generatedpass />",
                false, false, "Hi bobby, your new pass is myPassw0rd")
        );
    }

    @Test
    void shouldKeepPasswordImageInsideTheDataFolderForUnusualNames() throws EmailException {
        HtmlEmail email = stubPasswordMail(settings, sendMailSsl, "Your password is <generatedpass /> <image />",
            true, "serverName");
        given(sendMailSsl.sendEmail(anyString(), eq(email))).willReturn(true);

        emailService.sendPasswordMail("../evil", "user@example.com", "new_password");

        ArgumentCaptor<DataSource> source = ArgumentCaptor.forClass(DataSource.class);
        verify(email).embed(source.capture(), anyString());
        File image = ((FileDataSource) source.getValue()).getFile();
        assertThat(image.getParentFile(), equalTo(dataFolder));
    }

    @Test
    void shouldDeletePasswordImageWhenSendingFails() throws EmailException {
        HtmlEmail email = stubPasswordMail(settings, sendMailSsl, "Your password is <generatedpass />",
            true, "serverName");
        given(sendMailSsl.sendEmail(anyString(), eq(email))).willReturn(false);

        assertThat(emailService.sendPasswordMail("Player", "user@example.com", "new_password"), equalTo(false));

        verify(email).embed(any(DataSource.class), anyString());
        assertThat(new File(dataFolder, "Player_new_pass.jpg").exists(), equalTo(false));
    }

    @ParameterizedTest
    @MethodSource("creationErrorCases")
    void shouldHandleMailCreationError(boolean passwordMail, String address) throws EmailException {
        given(sendMailSsl.initializeMail(anyString())).willThrow(EmailException.class);
        if (passwordMail) {
            given(settings.getPasswordEmailMessage()).willReturn("Your password is <generatedpass />");
            given(sendMailSsl.hasAllInformation()).willReturn(true);
        }

        boolean result = passwordMail
            ? emailService.sendPasswordMail("Player", address, "new_password")
            : emailService.sendRecoveryCode("Player", address, "ABC1234");

        assertThat(result, equalTo(false));
        verify(sendMailSsl).initializeMail(address);
        verify(sendMailSsl, never()).sendEmail(anyString(), any(HtmlEmail.class));
    }

    private static Stream<Arguments> creationErrorCases() {
        return Stream.of(
            Arguments.of(true, "user@example.com"),
            Arguments.of(false, "player@example.org")
        );
    }

    @ParameterizedTest
    @MethodSource("recoveryMailCases")
    void shouldSendRecoveryCode(String name, String address, String code, String serverName,
                                String messageTemplate, boolean sendResult, boolean expectedResult,
                                String expectedMessage) throws EmailException {
        given(settings.getProperty(SecuritySettings.RECOVERY_CODE_HOURS_VALID)).willReturn(7);
        given(settings.getProperty(PluginSettings.SERVER_NAME)).willReturn(serverName);
        given(settings.getRecoveryCodeEmailMessage()).willReturn(messageTemplate);
        HtmlEmail email = mockInitializedEmail(sendMailSsl);
        given(sendMailSsl.sendEmail(anyString(), any(HtmlEmail.class))).willReturn(sendResult);

        boolean result = emailService.sendRecoveryCode(name, address, code);

        assertThat(result, equalTo(expectedResult));
        verify(sendMailSsl).initializeMail(address);
        assertThat(capturedMessage(sendMailSsl, email), equalTo(expectedMessage));
    }

    private static Stream<Arguments> recoveryMailCases() {
        return Stream.of(
            Arguments.of("Timmy", "tim@example.com", "12C56A", "serverName",
                "Hi <playername />, your code on <servername /> is <recoverycode /> (valid <hoursvalid /> hours)",
                true, true, "Hi Timmy, your code on serverName is 12C56A (valid 7 hours)"),
            Arguments.of("John", "user@example.com", "1DEF77", "Server? I barely know her!",
                "Hi <playername />, your code is <recoverycode /> for <servername />",
                false, false, "Hi John, your code is 1DEF77 for Server? I barely know her!")
        );
    }

    @Test
    void shouldEscapeHtmlInMailBody() throws EmailException {
        HtmlEmail email = stubPasswordMail(settings, sendMailSsl,
            "Hi <playername /> on <servername />: <generatedpass />", false, "A & B <Server>");
        given(sendMailSsl.sendEmail(anyString(), eq(email))).willReturn(true);

        emailService.sendPasswordMail("<script>", "user@example.com", "p&<w>\"'");

        assertThat(capturedMessage(sendMailSsl, email),
            equalTo("Hi &lt;script&gt; on A &amp; B &lt;Server&gt;: p&amp;&lt;w&gt;&quot;&#39;"));
    }

    @Test
    void shouldHandleNullNameAndNullValues() throws EmailException {
        HtmlEmail email = stubPasswordMail(settings, sendMailSsl,
            "Hi <playername /> from <servername />: <generatedpass />", false, null);
        given(sendMailSsl.sendEmail(anyString(), eq(email))).willReturn(true);

        assertThat(emailService.sendPasswordMail(null, "user@example.com", null), equalTo(true));
        assertThat(capturedMessage(sendMailSsl, email), equalTo("Hi  from : "));
    }

    @Test
    void shouldUseSafeImageFileNameForNullName() throws EmailException {
        HtmlEmail email = stubPasswordMail(settings, sendMailSsl,
            "Your password is <generatedpass /> <image />", true, "server");
        given(sendMailSsl.sendEmail(anyString(), eq(email))).willReturn(true);

        emailService.sendPasswordMail(null, "user@example.com", "new_password");

        ArgumentCaptor<DataSource> source = ArgumentCaptor.forClass(DataSource.class);
        verify(email).embed(source.capture(), anyString());
        File image = ((FileDataSource) source.getValue()).getFile();
        assertThat(image.getName(), equalTo("player_new_pass.jpg"));
    }

    @Test
    void shouldRenderRepeatedTagsEscapeOnceAndKeepUnrelatedMarkup() throws EmailException {
        HtmlEmail email = stubPasswordMail(settings, sendMailSsl,
            "<p><playername /></p><b><playername /></b><servername />"
                + "<generatedpass /><generatedpass /> <img src=\"cid:image\">",
            false, "A & B");
        given(sendMailSsl.sendEmail(anyString(), eq(email))).willReturn(true);

        emailService.sendPasswordMail("<Bob>", "user@example.com", "p&<w>");

        assertThat(capturedMessage(sendMailSsl, email), equalTo(
            "<p>&lt;Bob&gt;</p><b>&lt;Bob&gt;</b>A &amp; Bp&amp;&lt;w&gt;p&amp;&lt;w&gt; <img src=\"cid:image\">"));
    }

    @Test
    void shouldNotSendPasswordMailWithMissingTemplate() throws EmailException {
        given(settings.getPasswordEmailMessage()).willReturn(null);

        assertThat(emailService.sendPasswordMail("Player", "user@example.com", "new_password"), equalTo(false));

        verify(sendMailSsl, never()).sendEmail(anyString(), any(HtmlEmail.class));
    }

    @Test
    void shouldNotSendRecoveryCodeWithMissingTemplate() throws EmailException {
        given(settings.getProperty(SecuritySettings.RECOVERY_CODE_HOURS_VALID)).willReturn(7);
        given(settings.getRecoveryCodeEmailMessage()).willReturn(null);
        mockInitializedEmail(sendMailSsl);

        assertThat(emailService.sendRecoveryCode("Player", "user@example.com", "ABC1234"), equalTo(false));

        verify(sendMailSsl, never()).sendEmail(anyString(), any(HtmlEmail.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "  " })
    void shouldNotSendMailToBlankAddress(String address) throws EmailException {
        given(settings.getPasswordEmailMessage()).willReturn("Your password is <generatedpass />");
        given(sendMailSsl.hasAllInformation()).willReturn(true);

        assertThat(emailService.sendPasswordMail("Player", address, "new_password"), equalTo(false));

        verify(sendMailSsl, never()).initializeMail(any());
        verify(sendMailSsl, never()).sendEmail(anyString(), any(HtmlEmail.class));
    }
}
