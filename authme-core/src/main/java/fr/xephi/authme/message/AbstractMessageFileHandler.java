package fr.xephi.authme.message;

import com.google.common.annotations.VisibleForTesting;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.initialization.DataFolder;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.util.FileUtils;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import javax.annotation.PostConstruct;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import static fr.xephi.authme.message.MessagePathHelper.DEFAULT_LANGUAGE;

/**
 * Handles a YAML message file with a default file fallback.
 */
public abstract class AbstractMessageFileHandler implements Reloadable {

    /** Cap for cached language files, so client-supplied locales cannot grow the cache without bound. */
    private static final int MAX_CACHED_LANGUAGES = 64;
    /** Cap for cached "no such language" results. */
    private static final int MAX_CACHED_UNAVAILABLE = 64;
    /** Cap for per-language locks; extra locales share one lock instead of growing the map. */
    private static final int MAX_LANGUAGE_LOCKS = MAX_CACHED_LANGUAGES + MAX_CACHED_UNAVAILABLE;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(AbstractMessageFileHandler.class);

    private final File dataFolder;
    private final Settings settings;

    private volatile String filename;
    /** Initialized so lookups before the first reload take the normal missing-key path instead of failing. */
    private volatile FileConfiguration configuration = new YamlConfiguration();
    /** Server language, refreshed on reload so lookups don't hit the settings on every message. */
    private volatile String currentLanguage;
    private final String defaultFile;
    private final ConcurrentHashMap<String, FileConfiguration> languageCache = new ConcurrentHashMap<>();
    private final Set<String> unavailableLanguages = ConcurrentHashMap.newKeySet();
    /** Short-lived lock for cache mutation only; never held while a YAML file is read. */
    private final Object cacheLock = new Object();
    /** Per-language locks keep duplicate loads out without blocking other locales on the same monitor. */
    private final ConcurrentHashMap<String, Object> languageLocks = new ConcurrentHashMap<>();
    private final Object overflowLanguageLock = new Object();
    /** Bumped on reload so a load started before it cannot repopulate the freshly cleared caches. */
    private volatile long reloadGeneration;
    private final Function<String, FileConfiguration> languageLoader = language -> {
        File file = getMessageFile(createFilePath(language));
        return file.exists() ? YamlConfiguration.loadConfiguration(file) : null;
    };

    protected AbstractMessageFileHandler(@DataFolder File dataFolder, Settings settings) {
        this.dataFolder = dataFolder;
        this.settings = settings;
        this.defaultFile = createFilePath(DEFAULT_LANGUAGE);
    }

    @Override
    @PostConstruct
    public void reload() {
        String language = getLanguage();
        // A blank or missing configured language means "use the default file".
        currentLanguage = language == null || language.trim().isEmpty() ? DEFAULT_LANGUAGE : language;
        filename = createFilePath(currentLanguage);
        File messagesFile = initializeFile(filename);
        // An empty configuration keeps lookups on the normal missing-key path if no file could be resolved.
        configuration = messagesFile == null ? new YamlConfiguration() : YamlConfiguration.loadConfiguration(messagesFile);
        synchronized (cacheLock) {
            ++reloadGeneration;
            languageCache.clear();
            unavailableLanguages.clear();
        }
    }

    protected String getLanguage() {
        return settings.getProperty(PluginSettings.MESSAGES_LANGUAGE);
    }

    protected File getUserLanguageFile() {
        return new File(dataFolder, filename);
    }

    protected String getFilename() {
        return filename;
    }

    /**
     * Returns whether the message file configuration has an entry at the given path.
     *
     * @param path the path to verify
     * @return true if an entry exists for the path in the messages file, false otherwise
     */
    public boolean hasSection(String path) {
        return configuration.get(path) != null;
    }

    /**
     * Returns the message for the given key.
     *
     * @param key the key to retrieve the message for
     * @return the message
     */
    public String getMessage(String key) {
        String message = getMessageIfExists(key);
        return message == null ? "Error retrieving message '" + key + "'" : message;
    }

    /**
     * Returns the message for the given key only if it exists,
     * i.e. without falling back to the default file.
     *
     * @param key the key to retrieve the message for
     * @return the message, or {@code null} if not available
     */
    public String getMessageIfExists(String key) {
        return configuration.getString(key);
    }

    /**
     * Returns the message for the given key in the requested language only if it exists,
     * falling back to the server-configured language. Returns {@code null} if not found in either.
     *
     * @param key the key to retrieve the message for
     * @param language the AuthMe language code (e.g. {@code "fr"}), or {@code null} to use the server default
     * @return the message, or {@code null} if not available
     */
    public String getMessageIfExists(String key, String language) {
        String message = getLocalizedMessage(key, language);
        return message != null ? message : getMessageIfExists(key);
    }

    /**
     * Returns the message for the given key in the requested language, falling back to the
     * server-configured language if the requested language is unavailable or missing the key.
     *
     * @param key the key to retrieve the message for
     * @param language the AuthMe language code (e.g. {@code "fr"}), or {@code null} to use the server default
     * @return the message
     */
    public String getMessage(String key, String language) {
        String message = getLocalizedMessage(key, language);
        return message != null ? message : getMessage(key);
    }

    /**
     * Looks up a key in the requested language only, without any fallback. Returns {@code null}
     * when the requested language is the server default, could not be loaded, or lacks the key.
     * Callers apply the fallback so it is evaluated lazily and no supplier is allocated.
     *
     * @param key the key to retrieve
     * @param language the requested language, or null for the server default
     * @return the message in the requested language, or null if not available
     */
    private String getLocalizedMessage(String key, String language) {
        if (language == null || language.trim().isEmpty() || language.equals(currentLanguage)) {
            return null;
        }
        FileConfiguration config = languageCache.get(language);
        if (config == null) {
            config = loadLanguageConfiguration(language);
        }
        return config == null ? null : config.getString(key);
    }

    /**
     * Returns the lock for a language. The map is bounded; locales beyond the cap share a lock,
     * which only costs parallelism and never affects correctness.
     *
     * @param language the requested language code
     * @return the lock to hold while loading the language file
     */
    private Object languageLock(String language) {
        Object lock = languageLocks.get(language);
        if (lock != null) {
            return lock;
        }
        synchronized (cacheLock) {
            lock = languageLocks.get(language);
            if (lock == null) {
                if (languageLocks.size() >= MAX_LANGUAGE_LOCKS) {
                    return overflowLanguageLock;
                }
                lock = new Object();
                languageLocks.put(language, lock);
            }
            return lock;
        }
    }

    /**
     * Loads a language file once per locale. The per-language lock is held across the YAML read so
     * concurrent first lookups of the same locale cannot read it twice, while other locales load
     * in parallel. The shared lock is only held for fast cache mutations.
     *
     * @param language the requested language code
     * @return the configuration, or null if the language is unavailable
     */
    private FileConfiguration loadLanguageConfiguration(String language) {
        FileConfiguration config = languageCache.get(language);
        if (config != null) {
            return config;
        }
        if (unavailableLanguages.contains(language)) {
            return null;
        }
        Object lock = languageLock(language);
        synchronized (lock) {
            config = languageCache.get(language);
            if (config != null) {
                return config;
            }
            if (unavailableLanguages.contains(language)) {
                return null;
            }
            long generation = reloadGeneration;
            config = languageLoader.apply(language);
            synchronized (cacheLock) {
                if (generation != reloadGeneration) {
                    // A reload cleared the caches while the file was read; don't repopulate them.
                    return config;
                }
                if (config == null) {
                    // Evict one entry when full so every queried locale is recorded and stays
                    // bounded: a repeated miss must not redo the File.exists + classloader lookup.
                    if (unavailableLanguages.size() >= MAX_CACHED_UNAVAILABLE) {
                        Iterator<String> iterator = unavailableLanguages.iterator();
                        if (iterator.hasNext()) {
                            iterator.next();
                            iterator.remove();
                        }
                    }
                    unavailableLanguages.add(language);
                    return null;
                }
                if (languageCache.size() >= MAX_CACHED_LANGUAGES) {
                    Iterator<String> iterator = languageCache.keySet().iterator();
                    if (iterator.hasNext()) {
                        iterator.next();
                        iterator.remove();
                    }
                }
                FileConfiguration existing = languageCache.putIfAbsent(language, config);
                return existing == null ? config : existing;
            }
        }
    }

    /**
     * Returns the message file for the given path, copying it from the JAR if it is missing.
     *
     * @param filePath path to the message file
     * @return the message file (which may not exist if it could not be copied)
     */
    private File getMessageFile(String filePath) {
        File file = new File(dataFolder, filePath);
        if (!file.exists()) {
            // Copy from the stream we already opened instead of opening the same resource a second time.
            try (InputStream resource = FileUtils.getResourceFromJar(filePath)) {
                if (resource != null) {
                    if (FileUtils.createDirectory(file.getParentFile())) {
                        java.nio.file.Files.copy(resource, file.toPath());
                    } else {
                        logger.warning("Cannot create parent directories for '" + file + "'");
                    }
                }
            } catch (IOException e) {
                logger.logException("Could not copy message file '" + filePath + "' from JAR", e);
            }
        }
        return file;
    }

    /**
     * Creates the path to the messages file for the given language code.
     *
     * @param language the language code
     * @return path to the message file for the given language
     */
    protected abstract String createFilePath(String language);

    /**
     * Copies the messages file from the JAR to the local messages/ folder if it doesn't exist.
     *
     * @param filePath path to the messages file to use
     * @return the messages file to use
     */
    @VisibleForTesting
    File initializeFile(String filePath) {
        File file = getMessageFile(filePath);
        if (file.exists() || FileUtils.copyFileFromResource(file, defaultFile)) {
            return file;
        }
        logger.warning("Wanted to copy default messages file '" + defaultFile + "' from JAR but it didn't exist");
        return null;
    }
}
