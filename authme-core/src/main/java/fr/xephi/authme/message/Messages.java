package fr.xephi.authme.message;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.initialization.SettingsDependent;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.platform.BukkitCompatibilityAdapter;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.util.expiring.Duration;
import fr.xephi.authme.util.message.MiniMessageConverter;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.concurrent.TimeUnit;

/**
 * Class for retrieving and sending translatable messages to players.
 */
public class Messages implements SettingsDependent {

    // Custom Authme tag replaced to new line
    private static final String NEWLINE_TAG = "%nl%";

    // Global tag replacements
    private static final String USERNAME_TAG = "%username%";
    private static final String DISPLAYNAME_TAG = "%displayname%";

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(Messages.class);

    private final BukkitService bukkitService;
    private final MessagesFileHandler messagesFileHandler;
    private final BukkitCompatibilityAdapter compatibilityAdapter;
    /** Settings used on every message path, refreshed by {@link #reload(Settings)} instead of re-read per message. */
    private volatile boolean miniMessageEnabled;
    private volatile boolean perPlayerLocaleEnabled;

    /*
     * Constructor.
     */
    @Inject
    Messages(MessagesFileHandler messagesFileHandler, BukkitService bukkitService, Settings settings,
             BukkitCompatibilityAdapter compatibilityAdapter) {
        this.messagesFileHandler = messagesFileHandler;
        this.bukkitService = bukkitService;
        this.compatibilityAdapter = compatibilityAdapter;
        reload(settings);
    }

    Messages(MessagesFileHandler messagesFileHandler) {
        this(messagesFileHandler, null, null, null);
    }

    @Override
    public void reload(Settings settings) {
        miniMessageEnabled = settings != null
            && Boolean.TRUE.equals(settings.getProperty(PluginSettings.MINIMESSAGE_ENABLED));
        perPlayerLocaleEnabled = settings != null
            && Boolean.TRUE.equals(settings.getProperty(PluginSettings.PER_PLAYER_LOCALE));
    }

    /**
     * Send the given message code to the player.
     *
     * @param sender The entity to send the message to
     * @param key The key of the message to send
     */
    public void send(CommandSender sender, MessageKey key) {
        runOnSenderThread(sender, () -> sendLines(sender, retrieve(key, sender)));
    }

    /**
     * Send the given message code to the player with the given tag replacements. Note that this method
     * logs an error if the number of supplied replacements doesn't correspond to the number of tags
     * the message key contains.
     *
     * @param sender The entity to send the message to
     * @param key The key of the message to send
     * @param replacements The replacements to apply for the tags
     */
    public void send(CommandSender sender, MessageKey key, String... replacements) {
        runOnSenderThread(sender, () -> {
            String message = retrieveSingle(sender, key, replacements);
            sendLines(sender, message.indexOf('\n') < 0 ? new String[]{message} : message.split("\n"));
        });
    }

    /**
     * Retrieve the message from the text file and return it split by new line as an array.
     *
     * @param key The message key to retrieve
     * @param sender The entity to send the message to
     * @return The message split by new lines
     */
    public String[] retrieve(MessageKey key, CommandSender sender) {
        String message = retrieveMessage(key, sender);
        if (message.isEmpty()) {
            // Return empty array instead of array with 1 empty string as entry
            return new String[0];
        }
        if (message.indexOf('\n') < 0) {
            // Single-line messages are the common case: skip the split machinery entirely.
            return new String[]{message};
        }
        return message.split("\n");
    }

    /**
     * Returns the textual representation for the given duration.
     * Note that this class only supports the time units days, hour, minutes and seconds.
     *
     * @param duration the duration to build a text of
     * @return text of the duration
     */
    public String formatDuration(Duration duration) {
        long value = duration.getDuration();
        MessageKey timeUnitKey = getTimeUnitKey(duration.getTimeUnit(), value == 1);
        return value + " " + retrieveMessage(timeUnitKey, "");
    }

    private static MessageKey getTimeUnitKey(TimeUnit unit, boolean singular) {
        switch (unit) {
            case SECONDS: return singular ? MessageKey.SECOND : MessageKey.SECONDS;
            case MINUTES: return singular ? MessageKey.MINUTE : MessageKey.MINUTES;
            case HOURS: return singular ? MessageKey.HOUR : MessageKey.HOURS;
            case DAYS: return singular ? MessageKey.DAY : MessageKey.DAYS;
            default: return null;
        }
    }

    /**
     * Retrieve the message from the text file.
     *
     * @param key The message key to retrieve
     * @param sender The entity to send the message to
     * @return The message from the file
     */
    private String retrieveMessage(MessageKey key, CommandSender sender) {
        String language = PlayerLocaleResolver.resolveLanguage(perPlayerLocaleEnabled, sender, compatibilityAdapter);
        String displayName = sender instanceof Player ? ((Player) sender).getDisplayName() : sender.getName();
        return retrieveMessage(key, sender.getName(), displayName, language);
    }

    /**
     * Retrieve the message from the text file.
     *
     * @param key The message key to retrieve
     * @param name The name of the entity to send the message to
     * @return The message from the file
     */
    private String retrieveMessage(MessageKey key, String name) {
        return retrieveMessage(key, name, name, null);
    }

    private String retrieveMessage(MessageKey key, String name, String displayName, String language) {
        String message = MiniMessageConverter.convert(
            messagesFileHandler.getMessage(key.getKey(), language), miniMessageEnabled);
        return formatMessage(message, name, displayName);
    }

    private static String formatMessage(String message, String name, String displayName) {
        String formatted = message.indexOf('&') >= 0
            ? ChatColor.translateAlternateColorCodes('&', message)
            : message;
        // All global tags start with '%': one guard avoids three replace passes for plain messages.
        if (message.indexOf('%') >= 0) {
            formatted = replaceLiteral(formatted, NEWLINE_TAG, "\n");
            formatted = replaceLiteral(formatted, USERNAME_TAG, name);
            formatted = replaceLiteral(formatted, DISPLAYNAME_TAG, displayName);
        }
        return formatted;
    }

    /**
     * Replaces all literal occurrences of {@code target} with {@code replacement}, treating
     * {@code replacement} as plain text (so {@code $} and backslashes have no special meaning).
     * Unlike {@link String#replace(CharSequence, CharSequence)} this does not compile a
     * {@link java.util.regex.Pattern} and returns the original instance when nothing matches.
     */
    private static String replaceLiteral(String text, String target, String replacement) {
        int index = text.indexOf(target);
        if (index < 0) {
            return text;
        }
        StringBuilder builder = new StringBuilder(text.length() + replacement.length());
        int last = 0;
        while (index >= 0) {
            builder.append(text, last, index).append(replacement);
            last = index + target.length();
            index = text.indexOf(target, last);
        }
        builder.append(text, last, text.length());
        return builder.toString();
    }

    /**
     * Retrieve the given message code with the given tag replacements. Note that this method
     * logs an error if the number of supplied replacements doesn't correspond to the number of tags
     * the message key contains.
     *
     * @param sender The entity to send the message to
     * @param key The key of the message to send
     * @param replacements The replacements to apply for the tags
     * @return The message from the file with replacements
     */
    public String retrieveSingle(CommandSender sender, MessageKey key, String... replacements) {
        return applyReplacements(retrieveMessage(key, sender), key, replacements);
    }

    /**
     * Retrieve the given message code with the given tag replacements. Note that this method
     * logs an error if the number of supplied replacements doesn't correspond to the number of tags
     * the message key contains.
     *
     * @param name The name of the entity to send the message to
     * @param key The key of the message to send
     * @param replacements The replacements to apply for the tags
     * @return The message from the file with replacements
     */
    public String retrieveSingle(String name, MessageKey key, String... replacements) {
        return applyReplacements(retrieveMessage(key, name), key, replacements);
    }

    private String applyReplacements(String message, MessageKey key, String[] replacements) {
        String[] tags = key.getTags();
        if (replacements.length != tags.length) {
            logger.warning("Invalid number of replacements for message key '" + key + "'");
            return message;
        }
        if (message.indexOf('%') >= 0) {
            for (int i = 0; i < tags.length; ++i) {
                message = replaceLiteral(message, tags[i], replacements[i]);
            }
        }
        return message;
    }

    private void runOnSenderThread(CommandSender sender, Runnable action) {
        if (sender instanceof Player && bukkitService != null) {
            bukkitService.scheduleSyncTaskFromOptionallyAsyncTask((Player) sender, action);
        } else {
            action.run();
        }
    }

    private static void sendLines(CommandSender sender, String[] lines) {
        for (String line : lines) {
            sender.sendMessage(line);
        }
    }
}
