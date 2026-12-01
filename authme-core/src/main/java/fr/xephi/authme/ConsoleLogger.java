package fr.xephi.authme;

import com.google.common.annotations.VisibleForTesting;
import com.google.common.base.Throwables;
import fr.xephi.authme.output.LogLevel;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PluginSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.ExceptionUtils;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * AuthMe logger.
 */
public final class ConsoleLogger {

    private static final String NEW_LINE = System.lineSeparator();
    /** Formatter which formats dates to something like "[08-16 21:18:46]" for any given LocalDateTime. */
    private static final DateTimeFormatter DATE_FORMAT =
        DateTimeFormatter.ofPattern("'['MM-dd HH:mm:ss']'");

    // Outside references
    private static volatile File logFile;
    private static volatile Logger logger;

    // Shared state: the writer is buffered and guarded by its own monitor, not by the class monitor
    private static volatile Writer fileWriter;
    private static volatile int unflushedLines;

    @VisibleForTesting
    static final int FLUSH_EVERY_LINES = 32;

    // Individual state
    private final String name;
    private volatile LogLevel logLevel = LogLevel.INFO;

    /**
     * Constructor.
     *
     * @param name the name of this logger (the fully qualified class name using it)
     */
    public ConsoleLogger(String name) {
        this.name = name;
    }

    // Configurations

    public static synchronized void initialize(Logger logger, File logFile) {
        if (ConsoleLogger.logger != logger || ConsoleLogger.logFile != logFile) {
            closeFileWriter();
        }
        ConsoleLogger.logger = logger;
        ConsoleLogger.logFile = logFile;
    }

    /**
     * Sets logging settings which are shared by all logger instances.
     *
     * @param settings the settings to read from
     */
    public static void initializeSharedSettings(Settings settings) {
        if (settings.getProperty(SecuritySettings.USE_LOGGING)) {
            initializeFileWriter();
        } else {
            closeFileWriter();
        }
    }

    /**
     * Sets logging settings which are individual to all loggers.
     *
     * @param settings the settings to read from
     */
    public void initializeSettings(Settings settings) {
        LogLevel level = settings.getProperty(PluginSettings.LOG_LEVEL);
        this.logLevel = level != null ? level : LogLevel.INFO;
    }

    public LogLevel getLogLevel() {
        return logLevel;
    }

    public String getName() {
        return name;
    }

    // Logging methods

    /** Log a WARN message. */
    public void warning(String message) {
        Logger currentLogger = logger;
        if (currentLogger != null) {
            currentLogger.warning(message);
        }
        writeLog("[WARN] " + message);
    }

    /**
     * Log a Throwable with the provided message on WARNING level and save the stack trace to the log file.
     *
     * @param message The message to accompany the exception
     * @param th      The Throwable to log
     */
    public void logException(String message, Throwable th) {
        warning(message + " " + ExceptionUtils.formatException(th));
        writeLog(Throwables.getStackTraceAsString(th));
    }

    /** Log an INFO message. */
    public void info(String message) {
        Logger currentLogger = logger;
        if (currentLogger != null) {
            currentLogger.info(message);
        }
        writeLog("[INFO] " + message);
    }

    /**
     * Log a FINE message if enabled. Logs on INFO level because levels below INFO are disabled by Bukkit/Spigot.
     *
     * @param message The message to log
     */
    public void fine(String message) {
        if (logLevel.includes(LogLevel.FINE)) {
            Logger currentLogger = logger;
            if (currentLogger != null) {
                currentLogger.info(message);
            }
            writeLog("[FINE] " + message);
        }
    }

    // Debug log methods

    /**
     * Log a DEBUG message if enabled. Logs on INFO level with a "DEBUG" prefix because lower levels are disabled.
     *
     * @param message The message to log
     */
    public void debug(String message) {
        if (logLevel.includes(LogLevel.DEBUG)) {
            logAndWriteWithDebugPrefix(message);
        }
    }

    /**
     * Log the DEBUG message.
     *
     * @param message the message
     * @param param1 parameter to replace in the message
     */
    public void debug(String message, Object param1) {
        if (logLevel.includes(LogLevel.DEBUG)) {
            logAndWriteWithDebugPrefix(MessageFormat.format(message, param1));
        }
    }

    /**
     * Log the DEBUG message.
     *
     * @param message the message
     * @param param1 first param to replace in message
     * @param param2 second param to replace in message
     */
    public void debug(String message, Object param1, Object param2) {
        if (logLevel.includes(LogLevel.DEBUG)) {
            logAndWriteWithDebugPrefix(MessageFormat.format(message, param1, param2));
        }
    }

    /**
     * Log the DEBUG message.
     *
     * @param message the message
     * @param params the params to replace in the message
     */
    public void debug(String message, Object... params) {
        if (logLevel.includes(LogLevel.DEBUG)) {
            logAndWriteWithDebugPrefix(MessageFormat.format(message, params));
        }
    }

    /**
     * Log the DEBUG message from the supplier if enabled.
     *
     * @param msgSupplier the message supplier
     */
    public void debug(Supplier<String> msgSupplier) {
        if (logLevel.includes(LogLevel.DEBUG)) {
            logAndWriteWithDebugPrefix(msgSupplier.get());
        }
    }

    private void logAndWriteWithDebugPrefix(String message) {
        String debugMessage = "[DEBUG] " + message;
        Logger currentLogger = logger;
        if (currentLogger != null) {
            currentLogger.info(debugMessage);
        }
        writeLog(debugMessage);
    }

    // Helpers

    /** Flushes buffered lines and closes the file writer. */
    public static synchronized void closeFileWriter() {
        Writer writer = fileWriter;
        if (writer == null) {
            return;
        }
        fileWriter = null;
        unflushedLines = 0;
        synchronized (writer) {
            try {
                writer.flush();
            } catch (IOException e) {
                // Closing below is still the best effort we can make
                Logger currentLogger = logger;
                if (currentLogger != null) {
                    currentLogger.log(Level.WARNING, "Failed to flush AuthMe log file before closing", e);
                }
            } finally {
                try {
                    writer.close();
                } catch (IOException e) {
                    Logger currentLogger = logger;
                    if (currentLogger != null) {
                        currentLogger.log(Level.SEVERE, "Failed to close resource", e);
                    }
                }
            }
        }
    }

    /** Flushes buffered log lines to disk. Also happens automatically at the batch limit and on close. */
    public static void flushFileWriter() {
        Writer writer = fileWriter;
        if (writer == null) {
            return;
        }
        synchronized (writer) {
            if (fileWriter != writer) {
                return;
            }
            try {
                writer.flush();
                unflushedLines = 0;
            } catch (IOException e) {
                logWriteFailure(e);
            }
        }
    }

    /**
     * Releases the static logger, log file and file writer references on shutdown so a disabled plugin
     * (and its class loader) is not retained by this class.
     */
    public static synchronized void clearReferences() {
        closeFileWriter();
        logger = null;
        logFile = null;
    }

    /**
     * Write a message into the log file with a timestamp when file logging is enabled.
     *
     * @param message The message to write to the log
     */
    private static void writeLog(String message) {
        Writer writer = fileWriter;
        if (writer == null) {
            return;
        }
        String line = DATE_FORMAT.format(LocalDateTime.now()) + ": " + message + NEW_LINE;
        synchronized (writer) {
            if (fileWriter != writer) {
                return;
            }
            try {
                writer.write(line);
                if (++unflushedLines >= FLUSH_EVERY_LINES) {
                    writer.flush();
                    unflushedLines = 0;
                }
            } catch (IOException e) {
                logWriteFailure(e);
            }
        }
    }

    private static void logWriteFailure(IOException e) {
        Logger currentLogger = logger;
        if (currentLogger != null) {
            currentLogger.log(Level.WARNING, "Failed to write to AuthMe log file", e);
        }
    }

    /**
     * Populates the {@link #fileWriter} field if it is null, handling any exceptions that might arise.
     */
    private static synchronized void initializeFileWriter() {
        if (fileWriter == null && logFile != null) {
            try {
                fileWriter = new BufferedWriter(
                    new OutputStreamWriter(new FileOutputStream(logFile, true), StandardCharsets.UTF_8));
                unflushedLines = 0;
            } catch (Exception e) {
                Logger currentLogger = logger;
                if (currentLogger != null) {
                    currentLogger.log(Level.SEVERE, "Failed to create writer to AuthMe log file", e);
                }
            }
        }
    }
}
