package fr.xephi.authme.initialization;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.CacheDataSource;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.datasource.DataSourceType;
import fr.xephi.authme.datasource.MariaDB;
import fr.xephi.authme.datasource.MySQL;
import fr.xephi.authme.datasource.PostgreSqlDataSource;
import fr.xephi.authme.datasource.SQLite;
import fr.xephi.authme.datasource.mysqlextensions.MySqlExtensionsFactory;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;

import javax.inject.Inject;
import javax.inject.Provider;
import java.io.File;
import java.sql.SQLException;

/**
 * Creates the AuthMe data source. The result is built once and reused; tasks started while
 * creating it are tracked so that they can be cancelled on shutdown.
 */
public class DataSourceProvider implements Provider<DataSource> {

    private static final int SQLITE_MAX_SIZE = 4000;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(DataSourceProvider.class);
    private final TaskTracker taskTracker = new TaskTracker();

    @Inject
    @DataFolder
    private File dataFolder;
    @Inject
    private Settings settings;
    @Inject
    private BukkitService bukkitService;
    @Inject
    private PlayerCache playerCache;
    @Inject
    private MySqlExtensionsFactory mySqlExtensionsFactory;

    private volatile DataSource dataSource;

    @Override
    public synchronized DataSource get() {
        DataSource current = dataSource;
        if (current != null) {
            return current;
        }
        DataSource created = null;
        try {
            DataSourceType dataSourceType = settings.getProperty(DatabaseSettings.BACKEND);
            created = createBaseDataSource(dataSourceType);

            if (settings.getProperty(DatabaseSettings.USE_CACHING)) {
                created = new CacheDataSource(created, playerCache,
                    settings.getProperty(DatabaseSettings.USE_VIRTUAL_THREADS));
            }
            DataSource result = created;
            if (DataSourceType.SQLITE.equals(dataSourceType)) {
                taskTracker.track(bukkitService.runTaskAsynchronously(() -> {
                    int accounts = result.getAccountsRegistered();
                    if (accounts >= SQLITE_MAX_SIZE) {
                        logger.warning("YOU'RE USING THE SQLITE DATABASE WITH "
                            + accounts + "+ ACCOUNTS; FOR BETTER PERFORMANCE, PLEASE UPGRADE TO MYSQL!!");
                    }
                }));
            }
            dataSource = result;
            return result;
        } catch (Exception e) {
            // A partially created data source would otherwise leak its connection when wrapping or
            // scheduling fails after the base data source was opened.
            if (created != null) {
                try {
                    created.closeConnection();
                } catch (RuntimeException closeError) {
                    logger.logException("Could not close the data source after a failed initialization:", closeError);
                }
            }
            logger.logException("Could not create data source:", e);
            throw new IllegalStateException("Error during initialization of data source", e);
        }
    }

    /** Cancels the tasks started during data source creation. Safe to call repeatedly. */
    public void cancelPendingTasks() {
        taskTracker.close();
    }

    /** Creates the underlying data source. Overridable for tests. */
    protected DataSource createBaseDataSource(DataSourceType dataSourceType) throws SQLException {
        switch (dataSourceType) {
            case MYSQL:
                return new MySQL(settings, mySqlExtensionsFactory);
            case MARIADB:
                return new MariaDB(settings, mySqlExtensionsFactory);
            case POSTGRESQL:
                return new PostgreSqlDataSource(settings, mySqlExtensionsFactory);
            case SQLITE:
                return new SQLite(settings, dataFolder);
            default:
                throw new UnsupportedOperationException("Unknown data source type '" + dataSourceType + "'");
        }
    }
}
