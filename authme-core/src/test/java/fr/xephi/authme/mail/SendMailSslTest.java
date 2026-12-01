package fr.xephi.authme.mail;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.output.LogLevel;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.EmailSettings;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Properties;
import java.util.stream.Stream;

import static fr.xephi.authme.mail.MailTestFixtures.assertEmailObject;
import static fr.xephi.authme.mail.MailTestFixtures.assertSmtpTimeouts;
import static fr.xephi.authme.mail.MailTestFixtures.stubEmailSettings;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link SendMailSsl}.
 */
@ExtendWith(MockitoExtension.class)
class SendMailSslTest {

    @InjectMocks
    private SendMailSsl sendMailSsl;

    @Mock
    private Settings settings;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @Test
    void shouldHaveAllInformation() {
        given(settings.getProperty(EmailSettings.MAIL_ACCOUNT)).willReturn("mail@example.org");
        given(settings.getProperty(EmailSettings.MAIL_PASSWORD)).willReturn("pass1234");

        assertThat(sendMailSsl.hasAllInformation(), equalTo(true));
    }

    @ParameterizedTest
    @MethodSource("emailObjectCases")
    void shouldCreateEmailObject(String mailAddress, String expectedFrom, LogLevel logLevel) throws EmailException {
        stubEmailSettings(settings, 465, mailAddress, "Server administration", "Recover password", logLevel);

        HtmlEmail email = sendMailSsl.initializeMail("recipient@example.com");

        assertEmailObject(email, expectedFrom, "Server administration");
        assertThat(email.getSmtpPort(), equalTo("465"));
    }

    private static Stream<Arguments> emailObjectCases() {
        return Stream.of(
            Arguments.of("", "sender@example.org", LogLevel.DEBUG),
            Arguments.of("mail@example.com", "mail@example.com", LogLevel.INFO)
        );
    }

    @Test
    void shouldCreateEmailObjectWithOAuth2() throws EmailException {
        stubEmailSettings(settings, 587, "", "Admin", "Ricóber chur pasword ése", LogLevel.INFO);
        doReturn("oAuth2 token").when(settings).getProperty(EmailSettings.OAUTH2_TOKEN);

        HtmlEmail email = sendMailSsl.initializeMail("recipient@example.com");

        assertEmailObject(email, "sender@example.org", "Admin");
        assertThat(email.getSmtpPort(), equalTo("587"));
        assertThat(email.getSubject(), equalTo("Ricóber chur pasword ése"));

        Properties mailProperties = email.getMailSession().getProperties();
        assertThat(mailProperties.getProperty("mail.smtp.starttls.enable"), equalTo("true"));
        assertThat(mailProperties.getProperty("mail.smtp.starttls.required"), equalTo("true"));
        assertThat(mailProperties.getProperty("mail.smtp.auth.mechanisms"), equalTo("XOAUTH2"));
        assertThat(mailProperties.getProperty("mail.smtp.auth.plain.disable"), equalTo("true"));
        assertThat(mailProperties.getProperty(OAuth2SaslClientFactory.OAUTH_TOKEN_PROP), equalTo("oAuth2 token"));
        assertSmtpTimeouts(email);
    }

    @Test
    void shouldConfigureSmtpTimeouts() throws EmailException {
        stubEmailSettings(settings, 465, "", "Admin", "Recover password", LogLevel.INFO);

        HtmlEmail email = sendMailSsl.initializeMail("recipient@example.com");

        assertSmtpTimeouts(email);
    }

    @Test
    void shouldRestoreContextClassLoaderAfterSendFailure() throws EmailException {
        HtmlEmail email = mock(HtmlEmail.class);
        willThrow(new EmailException("mail server refused")).given(email).send();
        ClassLoader original = Thread.currentThread().getContextClassLoader();

        assertThat(sendMailSsl.sendEmail("body", email), equalTo(false));
        assertThat(Thread.currentThread().getContextClassLoader(), equalTo(original));

        verify(email).setHtmlMsg("body");
        verify(email).setTextMsg("body");
    }

    @Test
    void shouldRestoreContextClassLoaderAfterSuccessfulSend() throws EmailException {
        HtmlEmail email = mock(HtmlEmail.class);
        ClassLoader original = Thread.currentThread().getContextClassLoader();

        assertThat(sendMailSsl.sendEmail("body", email), equalTo(true));
        assertThat(Thread.currentThread().getContextClassLoader(), equalTo(original));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "  " })
    void shouldRejectBlankAccount(String account) {
        given(settings.getProperty(EmailSettings.MAIL_ACCOUNT)).willReturn(account);

        assertThat(sendMailSsl.hasAllInformation(), equalTo(false));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "  " })
    void shouldRejectBlankPassword(String password) {
        given(settings.getProperty(EmailSettings.MAIL_ACCOUNT)).willReturn("account@example.org");
        given(settings.getProperty(EmailSettings.MAIL_PASSWORD)).willReturn(password);

        assertThat(sendMailSsl.hasAllInformation(), equalTo(false));
    }

    @Test
    void shouldNotThrowOnUnexpectedSendFailure() throws EmailException {
        HtmlEmail email = mock(HtmlEmail.class);
        willThrow(new IllegalStateException("transport broke")).given(email).send();
        ClassLoader original = Thread.currentThread().getContextClassLoader();

        assertThat(sendMailSsl.sendEmail("body", email), equalTo(false));
        assertThat(Thread.currentThread().getContextClassLoader(), equalTo(original));
    }

    @Test
    void shouldSkipSendForInterruptedThread() throws EmailException {
        HtmlEmail email = mock(HtmlEmail.class);
        Thread.currentThread().interrupt();
        try {
            assertThat(sendMailSsl.sendEmail("body", email), equalTo(false));
            assertThat(Thread.currentThread().isInterrupted(), equalTo(true));
            verify(email, never()).send();
        } finally {
            Thread.interrupted();
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "  " })
    void shouldRejectBlankCredentialsWhenInitializingMail(String password) {
        given(settings.getProperty(EmailSettings.MAIL_ACCOUNT)).willReturn("account@example.org");
        given(settings.getProperty(EmailSettings.MAIL_PASSWORD)).willReturn(password);

        assertThrows(EmailException.class, () -> sendMailSsl.initializeMail("recipient@example.com"));
    }
}
