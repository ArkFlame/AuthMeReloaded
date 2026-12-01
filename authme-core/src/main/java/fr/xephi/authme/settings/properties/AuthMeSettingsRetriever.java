package fr.xephi.authme.settings.properties;

import ch.jalu.configme.SettingsHolder;
import ch.jalu.configme.configurationdata.ConfigurationData;
import ch.jalu.configme.configurationdata.ConfigurationDataBuilder;
import ch.jalu.configme.configurationdata.CommentsConfiguration;
import ch.jalu.configme.properties.Property;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Utility class responsible for retrieving all {@link Property} fields from {@link SettingsHolder} classes.
 */
public final class AuthMeSettingsRetriever {

    /** Sections in the order in which they are written to config.yml. */
    private static final String[] SECTION_NAMES = {
        "database", "security", "registration", "sessions", "protection", "proxy", "email", "misc"
    };

    /**
     * Root keys in the order in which they are written to config.yml. All properties of a root must stay
     * together: config.yml is written as a stream and revisiting a root would produce duplicate YAML keys.
     */
    private static final List<String> ROOT_ORDER = Arrays.asList(
        "DataSource", "settings", "Security", "3rdPartyFeature", "Protection", "Hooks", "Email",
        "GroupOptions", "Purge", "BackupSystem", "limbo", "Converter", "ExternalBoardOptions");

    /** Properties of RegistrationSettings that do not use the settings.registration prefix. */
    private static final List<String> REGISTRATION_PATHS = Arrays.asList(
        "settings.useWelcomeMessage", "settings.broadcastWelcomeMessage", "settings.delayJoinMessage",
        "settings.customJoinMessage", "settings.removeUnloggedLeaveMessage", "settings.removeJoinMessage",
        "settings.removeLeaveMessage", "settings.applyBlindEffect", "settings.preventOtherCase");

    /** Section headers added to the generated config.yml without changing any property path. */
    private static final String[][] SECTION_HEADERS = {
        {"DataSource", "DATABASE: connection, pool and column mapping settings."},
        {"settings.security", "SECURITY: password hashing, captcha, tempban and recovery settings."},
        {"settings.restrictions", "SECURITY: restrictions applied before a player logs in."},
        {"settings.GameMode", "SECURITY: game mode enforcement for unauthenticated players."},
        {"settings.unrestrictions", "SECURITY: exemptions from login-time restrictions."},
        {"Security", "SECURITY: server, privacy and email recovery protection."},
        {"3rdPartyFeature", "SECURITY: fixes for third-party plugins."},
        {"settings.registration", "REGISTRATION: registration flow, messages and dialogs."},
        {"settings.sessions", "SESSIONS: IP-based automatic login sessions."},
        {"Protection", "PROTECTION: country, GeoIP and antibot protection."},
        {"Hooks", "PROXY AND HOOKS: proxy forwarding and platform integrations."},
        {"Email", "EMAIL: SMTP, mail content and email recovery settings."}
    };

    private AuthMeSettingsRetriever() {
    }

    /**
     * Builds the configuration data for all property fields in AuthMe {@link SettingsHolder} classes.
     *
     * <p>Properties are grouped by root key and by section (database, security, registration, sessions,
     * protection, proxy, email, misc) so that the generated config.yml has a predictable layout without duplicate
     * YAML keys. Declaration order within a group is retained and all paths and defaults are unchanged.</p>
     *
     * @return configuration data
     */
    public static ConfigurationData buildConfigurationData() {
        ConfigurationData data = ConfigurationDataBuilder.createConfiguration(
            DatabaseSettings.class, PluginSettings.class, RestrictionSettings.class,
            EmailSettings.class, HooksSettings.class, ProtectionSettings.class,
            PurgeSettings.class, SecuritySettings.class, RegistrationSettings.class,
            LimboSettings.class, ConverterSettings.class);

        List<Property<?>> ordered = new ArrayList<>(data.getProperties());
        ordered.sort(Comparator
            .comparingInt((Property<?> property) -> rootRank(rootOf(property.getPath())))
            .thenComparingInt(property -> sectionOf(property.getPath())));

        Map<String, List<String>> commentsByPath = new LinkedHashMap<>(data.getAllComments());
        CommentsConfiguration comments = new CommentsConfiguration(commentsByPath);
        for (String[] header : SECTION_HEADERS) {
            if (!commentsByPath.containsKey(header[0])) {
                comments.setComment(header[0], header[1]);
            }
        }
        return ConfigurationDataBuilder.createConfiguration(ordered, comments);
    }

    private static String rootOf(String path) {
        int dot = path.indexOf('.');
        return dot < 0 ? path : path.substring(0, dot);
    }

    private static int rootRank(String root) {
        int index = ROOT_ORDER.indexOf(root);
        return index < 0 ? ROOT_ORDER.size() : index;
    }

    /**
     * Returns the index of the section a property belongs to. Visible for layout tests.
     *
     * @param path the property path
     * @return section index, as ordered in {@link #SECTION_NAMES}
     */
    static int sectionOf(String path) {
        if (path.startsWith("DataSource.")) {
            return 0;
        }
        if (path.startsWith("settings.security.") || path.startsWith("Security.")
            || path.startsWith("settings.restrictions.") || path.startsWith("3rdPartyFeature.")
            || path.startsWith("settings.GameMode.") || path.startsWith("settings.unrestrictions.")) {
            return 1;
        }
        if (path.startsWith("settings.registration.") || REGISTRATION_PATHS.contains(path)) {
            return 2;
        }
        if (path.startsWith("settings.sessions.")) {
            return 3;
        }
        if (path.startsWith("Protection.")) {
            return 4;
        }
        if (path.startsWith("Hooks.")) {
            return 5;
        }
        if (path.startsWith("Email.")) {
            return 6;
        }
        return 7;
    }
}
