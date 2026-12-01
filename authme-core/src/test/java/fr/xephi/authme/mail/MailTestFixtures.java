package fr.xephi.authme.mail;

import fr.xephi.authme.output.LogLevel;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.EmailSettings;
import fr.xephi.authme.settings.properties.PluginSettings;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;
import org.mockito.ArgumentCaptor;

import java.util.Properties;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Shared setup and assertions for the mail tests.
 */
final class MailTestFixtures {

    private MailTestFixtures() {
    }

    /** Stubs every setting read by {@link SendMailSsl#initializeMail(String)}. */
    static void stubEmailSettings(Settings settings, int smtpPort, String mailAddress,
                                  String senderName, String subject, LogLevel logLevel) {
        given(settings.getProperty(EmailSettings.SMTP_PORT)).willReturn(smtpPort);
        given(settings.getProperty(EmailSettings.SMTP_HOST)).willReturn("mail.example.com");
        given(settings.getProperty(EmailSettings.MAIL_ACCOUNT)).willReturn("sender@example.org");
        given(settings.getProperty(EmailSettings.MAIL_ADDRESS)).willReturn(mailAddress);
        given(settings.getProperty(EmailSettings.MAIL_PASSWORD)).willReturn("pass1234");
        given(settings.getProperty(EmailSettings.MAIL_SENDER_NAME)).willReturn(senderName);
        given(settings.getProperty(EmailSettings.RECOVERY_MAIL_SUBJECT)).willReturn(subject);
        given(settings.getProperty(EmailSettings.SSL_CHECK_SERVER_IDENTITY)).willReturn(true);
        given(settings.getProperty(PluginSettings.LOG_LEVEL)).willReturn(logLevel);
    }

    /** Mocks the email returned by {@link SendMailSsl#initializeMail(String)}. */
    static HtmlEmail mockInitializedEmail(SendMailSsl sendMailSsl) throws EmailException {
        HtmlEmail email = mock(HtmlEmail.class);
        given(sendMailSsl.initializeMail(anyString())).willReturn(email);
        return email;
    }

    /** Stubs the common password-mail settings and returns the initialized email mock. */
    static HtmlEmail stubPasswordMail(Settings settings, SendMailSsl sendMailSsl, String template,
                                      boolean asImage, String serverName) throws EmailException {
        given(settings.getPasswordEmailMessage()).willReturn(template);
        given(settings.getProperty(EmailSettings.PASSWORD_AS_IMAGE)).willReturn(asImage);
        if (template.contains("<servername />")) {
            given(settings.getProperty(PluginSettings.SERVER_NAME)).willReturn(serverName);
        }
        given(sendMailSsl.hasAllInformation()).willReturn(true);
        return mockInitializedEmail(sendMailSsl);
    }

    /** Returns the body passed to {@link SendMailSsl#sendEmail(String, HtmlEmail)}. */
    static String capturedMessage(SendMailSsl sendMailSsl, HtmlEmail email) {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(sendMailSsl).sendEmail(captor.capture(), eq(email));
        return captor.getValue();
    }

    /** Asserts recipient, sender and host of a mail created by {@link SendMailSsl}. */
    static void assertEmailObject(HtmlEmail email, String expectedFrom, String expectedSenderName) {
        assertThat(email, not(nullValue()));
        assertThat(email.getToAddresses(), hasSize(1));
        assertThat(email.getToAddresses().get(0).getAddress(), equalTo("recipient@example.com"));
        assertThat(email.getFromAddress().getAddress(), equalTo(expectedFrom));
        assertThat(email.getFromAddress().getPersonal(), equalTo(expectedSenderName));
        assertThat(email.getHostName(), equalTo("mail.example.com"));
        assertThat(email.getCharsetName(), equalTo("UTF-8"));
    }

    /** Asserts the socket timeouts on both the email and its mail session. */
    static void assertSmtpTimeouts(HtmlEmail email) throws EmailException {
        assertThat(email.getSocketTimeout(), equalTo(SendMailSsl.MAIL_SOCKET_TIMEOUT_MS));
        assertThat(email.getSocketConnectionTimeout(), equalTo(SendMailSsl.MAIL_CONNECTION_TIMEOUT_MS));
        Properties properties = email.getMailSession().getProperties();
        assertThat(properties.getProperty("mail.smtp.timeout"),
            equalTo(String.valueOf(SendMailSsl.MAIL_SOCKET_TIMEOUT_MS)));
        assertThat(properties.getProperty("mail.smtp.connectiontimeout"),
            equalTo(String.valueOf(SendMailSsl.MAIL_CONNECTION_TIMEOUT_MS)));
    }
}
