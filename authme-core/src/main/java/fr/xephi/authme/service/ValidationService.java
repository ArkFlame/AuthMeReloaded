package fr.xephi.authme.service;

import com.google.common.annotations.VisibleForTesting;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.permission.PlayerStatePermission;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.EmailSettings;
import fr.xephi.authme.settings.properties.ProtectionSettings;
import fr.xephi.authme.settings.properties.RestrictionSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.Utils;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import javax.annotation.PostConstruct;
import javax.inject.Inject;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Validation service.
 */
public class ValidationService implements Reloadable {
    
    private final ConsoleLogger logger = ConsoleLoggerFactory.get(ValidationService.class);

    @Inject
    private Settings settings;
    @Inject
    private DataSource dataSource;
    @Inject
    private PermissionsManager permissionsManager;
    @Inject
    private GeoIpService geoIpService;

    // Written by reload() on the main thread, read on async pre-login/login threads
    private volatile Pattern passwordRegex;
    private volatile Pattern emailRegex;
    private volatile Multimap<String, Pattern> restrictedNames;

    ValidationService() {
    }

    @PostConstruct
    @Override
    public void reload() {
        passwordRegex = Utils.safePatternCompile(settings.getProperty(RestrictionSettings.ALLOWED_PASSWORD_REGEX));
        emailRegex = Utils.safePatternCompile(settings.getProperty(RestrictionSettings.ALLOWED_EMAIL_REGEX));
        restrictedNames = settings.getProperty(RestrictionSettings.ENABLE_RESTRICTED_USERS)
            ? loadNameRestrictions(settings.getProperty(RestrictionSettings.RESTRICTED_USERS))
            : HashMultimap.create();
    }

    /**
     * Verifies whether a password is valid according to the plugin settings.
     *
     * @param password the password to verify
     * @param username the username the password is associated with
     * @return the validation result
     */
    public ValidationResult validatePassword(String password, String username) {
        // A null password cannot satisfy the character rule; avoid an NPE for a malformed request
        if (password == null) {
            return new ValidationResult(MessageKey.PASSWORD_CHARACTERS_ERROR, passwordRegex.pattern());
        }
        String passLow = password.toLowerCase(Locale.ROOT);
        if (!passwordRegex.matcher(passLow).matches()) {
            return new ValidationResult(MessageKey.PASSWORD_CHARACTERS_ERROR, passwordRegex.pattern());
        } else if (passLow.equalsIgnoreCase(username)) {
            return new ValidationResult(MessageKey.PASSWORD_IS_USERNAME_ERROR);
        } else if (password.length() < settings.getProperty(SecuritySettings.MIN_PASSWORD_LENGTH)
            || password.length() > settings.getProperty(SecuritySettings.MAX_PASSWORD_LENGTH)) {
            return new ValidationResult(MessageKey.INVALID_PASSWORD_LENGTH);
        } else if (settings.getProperty(SecuritySettings.UNSAFE_PASSWORDS).contains(passLow)) {
            return new ValidationResult(MessageKey.PASSWORD_UNSAFE_ERROR);
        }
        return new ValidationResult();
    }

    /**
     * Verifies whether the email is valid and admitted for use according to the plugin settings.
     *
     * @param email the email to verify
     * @return true if the email is valid, false otherwise
     */
    public boolean validateEmail(String email) {
        if (Utils.isEmailEmpty(email)) {
            return false;
        }
        int atIndex = email.indexOf('@');
        // Equivalent to isInsideString('@', email): the '@' must not be the first or last character
        return atIndex > 0 && atIndex < email.length() - 1
            && atIndex == email.lastIndexOf('@') && emailRegex.matcher(email).matches()
            && isAllowedByLists(email.substring(atIndex + 1),
                settings.getProperty(EmailSettings.DOMAIN_WHITELIST),
                settings.getProperty(EmailSettings.DOMAIN_BLACKLIST));
    }

    /**
     * Queries the database whether the email is still free for registration, i.e. whether the given
     * command sender may use the email to register a new account (as defined by settings and permissions).
     *
     * @param email the email to verify
     * @param sender the command sender
     * @return true if the email may be used, false otherwise (registration threshold has been exceeded)
     */
    public boolean isEmailFreeForRegistration(String email, CommandSender sender) {
        return permissionsManager.hasPermission(sender, PlayerStatePermission.ALLOW_MULTIPLE_ACCOUNTS)
            || dataSource.countAuthsByEmail(email) < settings.getProperty(EmailSettings.MAX_REG_PER_EMAIL);
    }

    /**
     * Checks whether the player's country is allowed to join the server, based on the given IP address
     * and the configured country whitelist or blacklist.
     *
     * @param hostAddress the IP address to verify
     * @return true if the IP address' country is allowed, false otherwise
     */
    public boolean isCountryAdmitted(String hostAddress) {
        // Read each list once: the old code fetched both properties twice per login
        List<String> whitelist = settings.getProperty(ProtectionSettings.COUNTRIES_WHITELIST);
        List<String> blacklist = settings.getProperty(ProtectionSettings.COUNTRIES_BLACKLIST);
        // Check if we have restrictions on country, if not return true and avoid the country lookup
        if (Utils.isCollectionEmpty(whitelist) && Utils.isCollectionEmpty(blacklist)) {
            return true;
        }

        String countryCode = geoIpService.getCountryCode(hostAddress);
        boolean isCountryAllowed = isAllowedByLists(countryCode, whitelist, blacklist);
        logger.debug("Country code `{0}` for `{1}` is allowed: {2}", countryCode, hostAddress, isCountryAllowed);
        return isCountryAllowed;
    }

    /**
     * Checks if the name is unrestricted according to the configured settings.
     *
     * @param name the name to verify
     * @return true if unrestricted, false otherwise
     */
    public boolean isUnrestricted(String name) {
        return name != null && settings.getProperty(RestrictionSettings.UNRESTRICTED_NAMES)
            .contains(name.toLowerCase(Locale.ROOT));
    }

    /**
     * Checks that the player meets any name restriction if present (IP/domain-based).
     *
     * @param player the player to check
     * @return true if the player may join, false if the player does not satisfy the name restrictions
     */
    public boolean fulfillsNameRestrictions(Player player) {
        Collection<Pattern> restrictions = restrictionsFor(player.getName());
        if (Utils.isCollectionEmpty(restrictions)) {
            return true;
        }

        InetSocketAddress socketAddress = player.getAddress();
        if (socketAddress == null) {
            // Disconnected before this check ran: the address cannot satisfy the rule (fail closed).
            return false;
        }
        return matchesRestrictions(restrictions, socketAddress.getAddress().getHostAddress(), socketAddress);
    }

    /**
     * Checks that the given name and address meet any configured name restrictions (IP/domain-based).
     * This overload can be used before a {@link Player} object is available (e.g. during pre-login).
     *
     * @param name    the player name to check (case-insensitive)
     * @param address the player's IP address
     * @return true if the player may join, false if the name restrictions are not satisfied
     */
    public boolean fulfillsNameRestrictions(String name, InetAddress address) {
        if (name == null || address == null) {
            // Fail closed: no usable identity to validate against a name restriction
            return false;
        }
        Collection<Pattern> restrictions = restrictionsFor(name);
        return Utils.isCollectionEmpty(restrictions)
            || matchesRestrictions(restrictions, address.getHostAddress(), new InetSocketAddress(address, 0));
    }

    /** @return the configured restrictions for the given name, or null when none exist */
    private Collection<Pattern> restrictionsFor(String name) {
        return restrictedNames.get(name.toLowerCase(Locale.ROOT));
    }

    /** The host name needs a blocking reverse DNS lookup, so it is only resolved when no rule matched the IP. */
    private boolean matchesRestrictions(Collection<Pattern> restrictions, String ip, InetSocketAddress socketAddress) {
        for (Pattern restriction : restrictions) {
            if (restriction.matcher(ip).matches()) {
                return true;
            }
        }
        String domain = getHostName(socketAddress);
        for (Pattern restriction : restrictions) {
            if (restriction.matcher(domain).matches()) {
                return true;
            }
        }
        return false;
    }

    @VisibleForTesting
    protected String getHostName(InetSocketAddress inetSocketAddr) {
        return inetSocketAddr.getHostName();
    }

    /**
     * Verifies whether the given value is allowed according to the given whitelist and blacklist settings.
     * Whitelist has precedence over blacklist: if a whitelist is set, the value is rejected if not present
     * in the whitelist.
     *
     * @param value the value to verify
     * @param whitelist the resolved whitelist values
     * @param blacklist the resolved blacklist values
     * @return true if the value is admitted by the lists, false otherwise
     */
    private static boolean isAllowedByLists(String value, List<String> whitelist, List<String> blacklist) {
        if (!Utils.isCollectionEmpty(whitelist)) {
            return containsIgnoreCase(whitelist, value);
        }
        return Utils.isCollectionEmpty(blacklist) || !containsIgnoreCase(blacklist, value);
    }

    private static boolean containsIgnoreCase(Collection<String> values, String value) {
        for (String entry : values) {
            if (entry.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Loads the configured name restrictions into a Multimap by player name (all-lowercase).
     *
     * @param configuredRestrictions the restriction rules to convert to a map
     * @return map of allowed IPs/domain names by player name
     */
    private Multimap<String, Pattern> loadNameRestrictions(Set<String> configuredRestrictions) {
        Multimap<String, Pattern> restrictions = HashMultimap.create();
        for (String restriction : configuredRestrictions) {
            int separator = restriction.indexOf(';');
            // The ';' must separate a non-empty name from a non-empty restriction, i.e. be
            // strictly inside the string; this also mirrors split() dropping trailing empty parts.
            if (separator > 0 && separator < restriction.length() - 1) {
                int ruleEnd = restriction.indexOf(';', separator + 1);
                String rule = restriction.substring(separator + 1, ruleEnd < 0 ? restriction.length() : ruleEnd);
                if (!rule.isEmpty()) {
                    try {
                        restrictions.put(restriction.substring(0, separator).toLowerCase(Locale.ROOT),
                            Pattern.compile(rule.startsWith("regex:")
                                ? rule.replace("regex:", "")
                                : rule.replace("*", "(.*)")));
                    } catch (PatternSyntaxException e) {
                        logger.warning("Ignoring restricted user rule with invalid regex: '" + restriction + "'");
                    }
                    continue;
                }
            }
            logger.warning("Restricted user rule must have a ';' separating name from restriction,"
                + " but found: '" + restriction + "'");
        }
        return restrictions;
    }

    public static final class ValidationResult {
        private final MessageKey messageKey;
        private final String[] args;

        /**
         * Constructor for a successful validation.
         */
        public ValidationResult() {
            this(null, (String[]) null);
        }

        /**
         * Constructor for a failed validation.
         *
         * @param messageKey message key of the validation error
         * @param args arguments for the message key
         */
        public ValidationResult(MessageKey messageKey, String... args) {
            this.messageKey = messageKey;
            this.args = args;
        }

        /**
         * Returns whether an error was found during the validation, i.e. whether the validation failed.
         *
         * @return true if there is an error, false if the validation was successful
         */
        public boolean hasError() {
            return messageKey != null;
        }

        public MessageKey getMessageKey() {
            return messageKey;
        }

        public String[] getArgs() {
            return args;
        }
    }
}
