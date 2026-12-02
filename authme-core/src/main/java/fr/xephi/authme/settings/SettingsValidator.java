package fr.xephi.authme.settings;

import ch.jalu.configme.properties.Property;
import ch.jalu.configme.resource.PropertyReader;
import fr.xephi.authme.process.register.RegistrationType;
import fr.xephi.authme.proxy.ProxySharedSecretValidator;
import fr.xephi.authme.security.crypts.BCryptHasher;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import fr.xephi.authme.settings.properties.EmailSettings;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.LimboSettings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.ProtectionSettings;
import fr.xephi.authme.settings.properties.PurgeSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static fr.xephi.authme.util.StringUtils.isBlank;

/**
 * Reports values that cannot possibly work, without changing or discarding them.
 *
 * <p>Only keys actually present in the configuration are checked, so configurations from older versions
 * (which rely on migrations and defaults) never produce spurious errors.</p>
 */
public final class SettingsValidator {

    private static final List<Property<Integer>> POSITIVE = Arrays.asList(
        PluginSettings.SESSIONS_TIMEOUT,
        RegistrationSettings.MESSAGE_INTERVAL,
        SecuritySettings.MIN_PASSWORD_LENGTH,
        SecuritySettings.DOUBLE_MD5_SALT_LENGTH,
        SecuritySettings.PBKDF2_NUMBER_OF_ROUNDS,
        SecuritySettings.CAPTCHA_LENGTH,
        SecuritySettings.CAPTCHA_COUNT_MINUTES_BEFORE_RESET,
        SecuritySettings.MAX_LOGIN_TEMPBAN,
        SecuritySettings.TEMPBAN_LENGTH,
        SecuritySettings.RECOVERY_CODE_HOURS_VALID,
        SecuritySettings.RECOVERY_CODE_MAX_TRIES,
        SecuritySettings.VERIFICATION_CODE_EXPIRATION_MINUTES,
        EmailSettings.SMTP_PORT,
        ProtectionSettings.ANTIBOT_INTERVAL,
        ProtectionSettings.ANTIBOT_DURATION,
        DatabaseSettings.MYSQL_POOL_SIZE,
        DatabaseSettings.MYSQL_CONNECTION_MAX_LIFETIME,
        PurgeSettings.DAYS_BEFORE_REMOVE_PLAYER);

    private static final List<Property<Integer>> NON_NEGATIVE = Arrays.asList(
        RegistrationSettings.REGISTER_MESSAGE_DELAY,
        RegistrationSettings.LOGIN_MESSAGE_DELAY,
        RestrictionSettings.LOGIN_TIMEOUT,
        RestrictionSettings.REGISTER_TIMEOUT,
        SecuritySettings.RECOVERY_CODE_LENGTH,
        RestrictionSettings.ALLOWED_MOVEMENT_RADIUS,
        EmailSettings.MAX_REG_PER_EMAIL,
        EmailSettings.DELAY_RECALL,
        EmailSettings.RECOVERY_PASSWORD_LENGTH,
        SecuritySettings.EMAIL_RECOVERY_COOLDOWN_SECONDS,
        SecuritySettings.PASSWORD_CHANGE_TIMEOUT,
        ProtectionSettings.ANTIBOT_DELAY,
        ProtectionSettings.QUICK_COMMANDS_DENIED_BEFORE_MILLISECONDS);

    private static final List<Property<?>> ENUMS = Arrays.asList(
        DatabaseSettings.BACKEND, PluginSettings.LOG_LEVEL,
        RegistrationSettings.REGISTRATION_TYPE, RegistrationSettings.REGISTER_SECOND_ARGUMENT,
        SecuritySettings.PASSWORD_HASH, SecuritySettings.LEGACY_HASHES,
        LimboSettings.LIMBO_PERSISTENCE_TYPE, LimboSettings.DISTRIBUTION_SIZE,
        LimboSettings.RESTORE_ALLOW_FLIGHT, LimboSettings.RESTORE_FLY_SPEED,
        LimboSettings.RESTORE_WALK_SPEED);

    private static final List<Property<String>> SQL_REQUIRED_STRINGS = Arrays.asList(
        DatabaseSettings.MYSQL_DATABASE, DatabaseSettings.MYSQL_TABLE);

    private static final List<Property<String>> MAIL_STRINGS = Arrays.asList(
        EmailSettings.SMTP_HOST, EmailSettings.MAIL_ACCOUNT, EmailSettings.MAIL_PASSWORD, EmailSettings.MAIL_ADDRESS);

    private static final List<Property<String>> MAIL_ACCOUNT_STRINGS = Arrays.asList(
        EmailSettings.MAIL_ACCOUNT, EmailSettings.MAIL_PASSWORD, EmailSettings.MAIL_ADDRESS);

    private SettingsValidator() {
    }

    /**
     * Validates the values present in the configuration.
     *
     * @param reader reader for the raw configuration
     * @return human-readable errors; empty if no impossible value was found
     */
    public static List<String> validate(PropertyReader reader) {
        List<String> errors = new ArrayList<>();
        for (Property<Integer> property : POSITIVE) {
            Integer value = reader.getInt(property.getPath());
            if (value != null && value <= 0) {
                errors.add("Invalid value '" + value + "' for '" + property.getPath() + "': must be greater than zero");
            }
        }
        for (Property<Integer> property : NON_NEGATIVE) {
            Integer value = reader.getInt(property.getPath());
            if (value != null && value < 0) {
                errors.add("Invalid value '" + value + "' for '" + property.getPath() + "': must not be negative");
            }
        }
        Object unregisterMinutes = reader.getObject(RegistrationSettings.UNREGISTER_AFTER_MINUTES.getPath());
        if (unregisterMinutes instanceof Number && ((Number) unregisterMinutes).longValue() <= 0) {
            errors.add("Invalid value '" + unregisterMinutes + "' for '"
                + RegistrationSettings.UNREGISTER_AFTER_MINUTES.getPath() + "': must be greater than zero");
        }
        Integer bcryptRounds = reader.getInt(HooksSettings.BCRYPT_LOG2_ROUND.getPath());
        if (bcryptRounds != null && (bcryptRounds < 4 || bcryptRounds > BCryptHasher.MAX_COST)) {
            errors.add("Invalid value '" + bcryptRounds + "' for '" + HooksSettings.BCRYPT_LOG2_ROUND.getPath()
                + "': must be between 4 and " + BCryptHasher.MAX_COST);
        }
        validateRequiredStrings(reader, errors);
        validateProxySharedSecret(reader, errors);
        for (Property<?> property : ENUMS) {
            validateEnum(property, reader, errors);
        }
        return errors;
    }

    private static void validateProxySharedSecret(PropertyReader reader, List<String> errors) {
        if (!Boolean.TRUE.equals(reader.getBoolean(HooksSettings.BUNGEECORD.getPath()))) {
            return;
        }
        String secret = reader.getString(HooksSettings.PROXY_SHARED_SECRET.getPath());
        errors.addAll(ProxySharedSecretValidator.validate(HooksSettings.PROXY_SHARED_SECRET.getPath(),
            secret == null ? "" : secret));
    }

    private static void validateRequiredStrings(PropertyReader reader, List<String> errors) {
        for (Property<String> property : SQL_REQUIRED_STRINGS) {
            String value = reader.getString(property.getPath());
            if (value != null && isBlank(value)) {
                errors.add("Invalid value for '" + property.getPath() + "': must not be empty with a SQL database");
            }
        }

        String registrationType = reader.getString(RegistrationSettings.REGISTRATION_TYPE.getPath());
        boolean mailRequired = registrationType != null
            && RegistrationType.EMAIL.name().equalsIgnoreCase(registrationType.trim());
        // Read each mail key once; both checks below reuse the same values.
        Map<Property<String>, String> mailValues = new LinkedHashMap<>();
        for (Property<String> property : MAIL_STRINGS) {
            mailValues.put(property, reader.getString(property.getPath()));
        }
        boolean partiallyConfigured = isPartiallyConfiguredMail(mailValues);
        for (Property<String> property : MAIL_STRINGS) {
            String value = mailValues.get(property);
            if (value == null) {
                continue;
            }
            if (isBlank(value) && (mailRequired || partiallyConfigured)) {
                errors.add("Invalid value for '" + property.getPath() + "': must not be empty when email is used");
            }
        }
    }

    private static boolean isPartiallyConfiguredMail(Map<Property<String>, String> mailValues) {
        for (Property<String> property : MAIL_ACCOUNT_STRINGS) {
            if (!isBlank(mailValues.get(property))) {
                return true;
            }
        }
        return false;
    }

    private static void validateEnum(Property<?> property, PropertyReader reader, List<String> errors) {
        Object value = reader.getObject(property.getPath());
        if (value == null) {
            return;
        }
        Class<? extends Enum<?>> enumClass = enumClassOf(property);
        if (enumClass == null) {
            return;
        }
        Collection<?> values = value instanceof Collection<?>
            ? (Collection<?>) value
            : Arrays.asList(value);
        for (Object entry : values) {
            String name = String.valueOf(entry);
            if (!isKnownEnumValue(enumClass, name)) {
                errors.add("Invalid value '" + name + "' for '" + property.getPath() + "': expected one of "
                    + knownEnumValues(enumClass));
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Enum<?>> enumClassOf(Property<?> property) {
        if (property instanceof EnumSetProperty<?>) {
            return ((EnumSetProperty<?>) property).getEnumClass();
        }
        Class<?> clazz = property.getDefaultValue().getClass();
        if (clazz.isAnonymousClass()) {
            clazz = clazz.getEnclosingClass();
        }
        return (Class<? extends Enum<?>>) clazz;
    }

    private static boolean isKnownEnumValue(Class<? extends Enum<?>> enumClass, String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(enumClass.getEnumConstants())
            .anyMatch(constant -> constant.name().toLowerCase(Locale.ROOT).equals(normalized));
    }

    private static String knownEnumValues(Class<? extends Enum<?>> enumClass) {
        StringBuilder names = new StringBuilder();
        for (Enum<?> constant : enumClass.getEnumConstants()) {
            if (names.length() > 0) {
                names.append(", ");
            }
            names.append(constant.name());
        }
        return names.toString();
    }
}
