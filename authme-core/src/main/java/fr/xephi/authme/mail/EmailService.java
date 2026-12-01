package fr.xephi.authme.mail;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.initialization.DataFolder;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.EmailSettings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.FileUtils;
import fr.xephi.authme.util.StringUtils;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;

import javax.activation.FileDataSource;
import javax.imageio.ImageIO;
import javax.inject.Inject;
import java.io.File;
import java.io.IOException;

/**
 * Creates emails and sends them.
 */
public class EmailService {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(EmailService.class);

    private final File dataFolder;
    private final Settings settings;
    private final SendMailSsl sendMailSsl;

    @Inject
    EmailService(@DataFolder File dataFolder, Settings settings, SendMailSsl sendMailSsl) {
        this.dataFolder = dataFolder;
        this.settings = settings;
        this.sendMailSsl = sendMailSsl;
    }

    public boolean hasAllInformation() {
        return sendMailSsl.hasAllInformation();
    }

    /**
     * Sends an email to the user with his new password.
     *
     * @param name the name of the player
     * @param mailAddress the player's email
     * @param newPass the new password
     * @return true if email could be sent, false otherwise
     */
    public boolean sendPasswordMail(String name, String mailAddress, String newPass) {
        String template = settings.getPasswordEmailMessage();
        if (template == null) {
            logger.warning("Cannot send password email: the message template is missing");
            return false;
        }
        HtmlEmail email = initializeCheckedMail(mailAddress,
            "Cannot perform email registration: not all email settings are complete",
            "Failed to create email with the given settings:");
        if (email == null) {
            return false;
        }

        String mailText = replaceTags(template, name, "<generatedpass />", newPass);
        // Generate an image?
        File file = null;
        if (settings.getProperty(EmailSettings.PASSWORD_AS_IMAGE)) {
            try {
                // The name only seeds a temporary file name; never let it leave the data folder
                String safeName = StringUtils.isBlank(name) ? "player" : name.replaceAll("[^A-Za-z0-9_]", "_");
                File generated = new File(dataFolder, safeName + "_new_pass.jpg");
                ImageIO.write(ImageGenerator.generateImage(newPass), "jpg", generated);
                file = generated;
                String tag = email.embed(new FileDataSource(file), file.getName());
                mailText = mailText.replace("<image />", "<img src=\"cid:" + tag + "\">");
            } catch (IOException | EmailException | RuntimeException e) {
                logger.logException(
                    "Unable to send new password as image for email " + mailAddress + ":", e);
            }
        }

        try {
            return sendMailSsl.sendEmail(mailText, email);
        } finally {
            FileUtils.delete(file);
        }
    }

    /**
     * Sends an email to the user with the temporary verification code.
     *
     * @param name the name of the player
     * @param mailAddress the player's email
     * @param code the verification code
     * @return true if email could be sent, false otherwise
     */
    public boolean sendVerificationMail(String name, String mailAddress, String code) {
        HtmlEmail mail = initializeCheckedMail(mailAddress,
            "Cannot send verification email: not all email settings are complete",
            "Failed to create verification email with the given settings:");
        return mail != null && sendCodeMail(mail, name, code, "<generatedcode />", "<minutesvalid />",
            settings.getProperty(SecuritySettings.VERIFICATION_CODE_EXPIRATION_MINUTES),
            settings.getVerificationEmailMessage());
    }

    /**
     * Sends an email to the new address with a code to confirm the address change.
     *
     * @param name  the name of the player
     * @param email the new email address to confirm
     * @param code  the confirmation code
     * @return true if email could be sent, false otherwise
     */
    public boolean sendEmailConfirmationMail(String name, String email, String code) {
        // TTL matches PendingEmailVerificationCache.TTL_MS (10 minutes)
        HtmlEmail mail = initializeCheckedMail(email,
            "Cannot send email confirmation: not all email settings are complete",
            "Failed to create email confirmation mail with the given settings:");
        return mail != null && sendCodeMail(mail, name, code, "<generatedcode />", "<minutesvalid />", 10,
            settings.getEmailConfirmationMessage());
    }

    /**
     * Sends an email to the user with a recovery code for the password recovery process.
     *
     * @param name the name of the player
     * @param email the player's email address
     * @param code the recovery code
     * @return true if email could be sent, false otherwise
     */
    public boolean sendRecoveryCode(String name, String email, String code) {
        HtmlEmail mail = initializeMail(email, "Failed to create email for recovery code:");
        return mail != null && sendCodeMail(mail, name, code, "<recoverycode />", "<hoursvalid />",
            settings.getProperty(SecuritySettings.RECOVERY_CODE_HOURS_VALID),
            settings.getRecoveryCodeEmailMessage());
    }

    /** Initializes a mail after verifying that all email settings are complete. */
    private HtmlEmail initializeCheckedMail(String address, String warning, String errorMessage) {
        if (!hasAllInformation()) {
            logger.warning(warning);
            return null;
        }
        return initializeMail(address, errorMessage);
    }

    /** Replaces the code tags in the template and sends the given mail. */
    private boolean sendCodeMail(HtmlEmail mail, String name, String code, String codeTag,
                                 String validityTag, int validFor, String template) {
        if (template == null) {
            logger.warning("Cannot send email: the message template is missing");
            return false;
        }
        return sendMailSsl.sendEmail(
            replaceTags(template, name, codeTag, code, validityTag, String.valueOf(validFor)), mail);
    }

    /**
     * Creates a mail object, logging the given message and returning null if the settings are invalid.
     */
    private HtmlEmail initializeMail(String mailAddress, String errorMessage) {
        if (StringUtils.isBlank(mailAddress)) {
            logger.warning("Cannot send email: the recipient address is empty");
            return null;
        }
        try {
            return sendMailSsl.initializeMail(mailAddress);
        } catch (EmailException e) {
            logger.logException(errorMessage, e);
            return null;
        }
    }

    /**
     * Renders the immutable template in one pass: every substituted value is escaped only on its
     * first occurrence and the template is copied once instead of once per tag. Names, passwords
     * and codes are user-controlled and must not be able to inject markup into the mail body.
     */
    private String replaceTags(String mailText, String name, String... tagValuePairs) {
        StringBuilder result = new StringBuilder(mailText.length());
        String escapedName = null;
        String escapedServer = null;
        String[] escapedValues = new String[tagValuePairs.length];
        int index = 0;
        while (index < mailText.length()) {
            int start = mailText.indexOf('<', index);
            if (start < 0) {
                result.append(mailText, index, mailText.length());
                break;
            }
            result.append(mailText, index, start);
            int end = mailText.indexOf('>', start);
            if (end < 0) {
                result.append(mailText, start, mailText.length());
                break;
            }
            ++end;
            String value = null;
            if (isTag(mailText, start, end, "<playername />")) {
                if (escapedName == null) {
                    escapedName = escapeHtml(name);
                }
                value = escapedName;
            } else if (isTag(mailText, start, end, "<servername />")) {
                if (escapedServer == null) {
                    escapedServer = escapeHtml(settings.getProperty(PluginSettings.SERVER_NAME));
                }
                value = escapedServer;
            } else {
                for (int i = 0; i < tagValuePairs.length; i += 2) {
                    if (isTag(mailText, start, end, tagValuePairs[i])) {
                        if (escapedValues[i + 1] == null) {
                            escapedValues[i + 1] = escapeHtml(tagValuePairs[i + 1]);
                        }
                        value = escapedValues[i + 1];
                        break;
                    }
                }
            }
            if (value == null) {
                // Unknown markup is copied verbatim; keep scanning in case it contains a tag.
                result.append('<');
                index = start + 1;
            } else {
                result.append(value);
                index = end;
            }
        }
        return result.toString();
    }

    private static boolean isTag(String text, int start, int end, String tag) {
        return end - start == tag.length() && text.regionMatches(start, tag, 0, tag.length());
    }

    /** Escapes the characters that could introduce an HTML tag or entity. */
    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder escaped = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); ++i) {
            char c = value.charAt(i);
            switch (c) {
                case '&':
                    escaped.append("&amp;");
                    break;
                case '<':
                    escaped.append("&lt;");
                    break;
                case '>':
                    escaped.append("&gt;");
                    break;
                case '"':
                    escaped.append("&quot;");
                    break;
                case '\'':
                    escaped.append("&#39;");
                    break;
                default:
                    escaped.append(c);
            }
        }
        return escaped.toString();
    }
}
