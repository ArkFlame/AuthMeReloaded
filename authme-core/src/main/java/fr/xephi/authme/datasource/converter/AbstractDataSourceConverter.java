package fr.xephi.authme.datasource.converter;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.datasource.DataSourceType;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;

import static fr.xephi.authme.util.Utils.logAndSendMessage;

/**
 * Converts from one AuthMe data source type to another.
 *
 * @param <S> the source type to convert from
 */
public abstract class AbstractDataSourceConverter<S extends DataSource> implements Converter {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(getClass());

    /** Number of new accounts sent to the destination in one batch insert. */
    static final int BATCH_SIZE = 200;

    private final DataSource destination;
    private final DataSourceType destinationType;

    /**
     * Constructor.
     *
     * @param destination the data source to convert to
     * @param destinationType the data source type of the destination. The given data source is checked that its
     *                        type corresponds to this type before the conversion is started, enabling us to just pass
     *                        the current data source and letting this class check that the types correspond.
     */
    public AbstractDataSourceConverter(DataSource destination, DataSourceType destinationType) {
        this.destination = destination;
        this.destinationType = destinationType;
    }

    /**
     * @return the configured destination type
     */
    protected DataSourceType getDestinationType() {
        return destinationType;
    }

    // Implementation note: Because of ForceFlatToSqlite it is possible that the CommandSender is null,
    // which is never the case when a converter is launched from the /authme converter command.
    @Override
    public void execute(CommandSender sender) {
        if (destinationType != destination.getType()) {
            if (sender != null) {
                sender.sendMessage("Please configure your connection to "
                    + destinationType + " and re-run this command");
            }
            return;
        }

        S source;
        try {
            source = getSource();
        } catch (Exception e) {
            logAndSendMessage(sender, "The data source to convert from could not be initialized");
            logger.logException("Could not initialize source:", e);
            return;
        }

        // The source is a freshly created data source (a new connection/pool), whereas the
        // destination is the live, shared one. Always release the source's connections when
        // the conversion is done, including when a database error aborts the loop.
        try {
            List<String> skippedPlayers = new ArrayList<>();
            List<String> failedPlayers = new ArrayList<>();
            List<PlayerAuth> pending = new ArrayList<>(BATCH_SIZE);
            for (PlayerAuth auth : source.getAllAuths()) {
                String nickname = null;
                try {
                    nickname = auth.getNickname();
                    if (destination.isAuthAvailable(nickname)) {
                        skippedPlayers.add(nickname);
                    } else {
                        pending.add(auth);
                        if (pending.size() >= BATCH_SIZE) {
                            saveBatch(destination, pending, failedPlayers);
                            pending = new ArrayList<>(BATCH_SIZE);
                        }
                    }
                } catch (RuntimeException e) {
                    failedPlayers.add(nickname != null ? nickname : "<unknown>");
                    logger.logException("Could not convert account '" + nickname + "', skipping", e);
                }
            }
            saveBatch(destination, pending, failedPlayers);

            if (!skippedPlayers.isEmpty()) {
                logAndSendMessage(sender, "Skipped conversion for players which were already in "
                    + destinationType + ": " + String.join(", ", skippedPlayers));
            }
            if (!failedPlayers.isEmpty()) {
                logAndSendMessage(sender, "Could not save these players to " + destinationType + ": "
                    + String.join(", ", failedPlayers));
            }
            logAndSendMessage(sender, "Database successfully converted from " + source.getType()
                + " to " + destinationType);
        } finally {
            if (source != destination) {
                source.closeConnection();
            }
        }
    }

    /**
     * Persists one chunk in a single batch write. When the batch reports failure the accounts are
     * retried one by one, because the default implementation may have written some of them already;
     * only accounts still absent are saved again, so a partial write is not reported as a failure.
     * The chunk itself is left untouched so a caller may still inspect what was sent.
     */
    private void saveBatch(DataSource destination, List<PlayerAuth> chunk, List<String> failedPlayers) {
        if (chunk.isEmpty()) {
            return;
        }
        boolean saved;
        try {
            saved = destination.saveAuthBatch(chunk);
        } catch (RuntimeException e) {
            logger.logException("Batch insert failed, retrying accounts individually:", e);
            saved = false;
        }
        if (!saved) {
            for (PlayerAuth auth : chunk) {
                String nickname = null;
                try {
                    nickname = auth.getNickname();
                    if (destination.isAuthAvailable(nickname)) {
                        continue;
                    }
                    if (!destination.saveAuth(auth)) {
                        failedPlayers.add(nickname);
                        continue;
                    }
                    // Mirror the original per-row path: a failed batch may have rolled the base row
                    // back, so session, quit location and premium UUID must be restored too.
                    destination.updateSession(auth);
                    if (auth.getWorld() != null) {
                        destination.updateQuitLoc(auth);
                    }
                    if (auth.getPremiumUuid() != null) {
                        destination.updatePremiumUuid(auth);
                    }
                } catch (RuntimeException e) {
                    failedPlayers.add(nickname != null ? nickname : "<unknown>");
                    logger.logException("Could not convert account '" + nickname + "', skipping", e);
                }
            }
        }
    }
    /**
     * @return the data source to convert from
     * @throws Exception during initialization of source
     */
    protected abstract S getSource() throws Exception;
}
