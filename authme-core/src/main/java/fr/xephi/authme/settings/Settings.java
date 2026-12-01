package fr.xephi.authme.settings;

import ch.jalu.configme.SettingsManagerImpl;
import ch.jalu.configme.configurationdata.ConfigurationData;
import ch.jalu.configme.migration.MigrationService;
import ch.jalu.configme.resource.PropertyResource;
import com.google.common.io.Files;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static fr.xephi.authme.util.FileUtils.copyFileFromResource;

/**
 * The AuthMe settings manager.
 */
public class Settings extends SettingsManagerImpl {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(Settings.class);
    private final File pluginFolder;
    /** Immutable snapshot: readers see either all messages from before a reload or all from after it. */
    private volatile EmailMessages emailMessages;

    /**
     * Constructor.
     *
     * @param pluginFolder the AuthMe plugin folder
     * @param resource the property resource to read and write properties to
     * @param migrationService migration service to check the settings file with
     * @param configurationData configuration data (properties and comments)
     */
    public Settings(File pluginFolder, PropertyResource resource, MigrationService migrationService,
                    ConfigurationData configurationData) {
        super(resource, configurationData, migrationService);
        this.pluginFolder = pluginFolder;
        loadSettingsFromFiles();
    }

    /**
     * Return the text to use in email registrations.
     *
     * @return The email message
     */
    public String getPasswordEmailMessage() {
        return emailMessages.password;
    }

    /**
     * Return the text for verification emails (before sensitive commands can be used).
     *
     * @return The email message
     */
    public String getVerificationEmailMessage() {
        return emailMessages.verification;
    }

    /**
     * Return the text to use when someone requests to receive a recovery code.
     *
     * @return The email message
     */
    public String getRecoveryCodeEmailMessage() {
        return emailMessages.recoveryCode;
    }

    /**
     * Return the text to use when a player confirms a new email address.
     *
     * @return The email message
     */
    public String getEmailConfirmationMessage() {
        return emailMessages.emailConfirmation;
    }

    private void loadSettingsFromFiles() {
        emailMessages = new EmailMessages(readFile("email.html"), readFile("verification_code_email.html"),
            readFile("recovery_code_email.html"), readFile("email_confirmation_email.html"));
    }

    @Override
    public void reload() {
        super.reload();
        loadSettingsFromFiles();
    }

    /**
     * Reads a file from the plugin folder or copies it from the JAR to the plugin folder.
     *
     * @param filename the file to read
     * @return the file's contents
     */
    private String readFile(String filename) {
        final File file = new File(pluginFolder, filename);
        if (!copyFileFromResource(file, filename)) {
            logger.warning("Failed to copy file '" + filename + "' from JAR");
            return "";
        }
        try {
            return Files.asCharSource(file, StandardCharsets.UTF_8).read();
        } catch (IOException e) {
            logger.logException("Failed to read file '" + filename + "':", e);
        }
        return "";
    }

    private static final class EmailMessages {
        private final String password;
        private final String verification;
        private final String recoveryCode;
        private final String emailConfirmation;

        private EmailMessages(String password, String verification, String recoveryCode, String emailConfirmation) {
            this.password = password;
            this.verification = verification;
            this.recoveryCode = recoveryCode;
            this.emailConfirmation = emailConfirmation;
        }
    }
}
