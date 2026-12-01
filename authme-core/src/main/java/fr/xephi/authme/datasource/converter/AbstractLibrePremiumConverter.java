package fr.xephi.authme.datasource.converter;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.util.UuidUtils;
import org.bukkit.command.CommandSender;

import java.io.File;
import java.sql.ResultSet;
import java.sql.SQLException;

import static fr.xephi.authme.util.Utils.logAndSendMessage;

/**
 * Shared conversion flow for plugins storing accounts in the {@code librepremium_data} table.
 * LibreLogin and NexAuth share the config layout and columns; they differ only in their
 * config path, type identifiers, algorithm name and timestamp representation.
 */
abstract class AbstractLibrePremiumConverter implements Converter {

    private static final String DEFAULT_SQLITE_FILENAME = "user-data.db";
    private static final String QUERY = "SELECT last_nickname, hashed_password, salt, algo, "
        + "ip, email, joined, last_seen, uuid, premium_uuid, secret FROM librepremium_data";

    private final DataSource dataSource;
    private final ConsoleLogger logger;
    private final String configPath;
    private final String pluginName;
    private final String typePrefix;
    private final String sqliteFolder;
    private final String argonAlgo;

    AbstractLibrePremiumConverter(DataSource dataSource, ConsoleLogger logger, String configPath,
                                  String pluginName, String typePrefix, String sqliteFolder, String argonAlgo) {
        this.dataSource = dataSource;
        this.logger = logger;
        this.configPath = configPath;
        this.pluginName = pluginName;
        this.typePrefix = typePrefix;
        this.sqliteFolder = sqliteFolder;
        this.argonAlgo = argonAlgo;
    }

    @Override
    public void execute(CommandSender sender) {
        File configFile = new File(configPath);
        if (!ConverterUtils.hasConfigFile(sender, configFile, pluginName)) {
            return;
        }

        ResultSetImporter importer = rs -> ConverterUtils.importRows(rs, dataSource, sender, pluginName, logger,
            row -> ConverterUtils.toLowerCaseOrNull(row.getString("last_nickname")), this::buildAuth);
        String dbType = ConverterUtils.readHoconValue(configFile, "type", typePrefix + "sqlite");
        if ((typePrefix + "sqlite").equals(dbType)) {
            String sqliteFilename = ConverterUtils.readHoconValue(configFile, "path", DEFAULT_SQLITE_FILENAME);
            File dbFile = new File(sqliteFolder + sqliteFilename);
            new SqliteImportTask(dataSource, dbFile, QUERY, pluginName, logger, importer,
                pluginName + " conversion failed: SQLite database not found at " + dbFile.getPath()).execute(sender);
        } else if ((typePrefix + "mysql").equals(dbType) || (typePrefix + "postgresql").equals(dbType)) {
            new SqlImportTask(dataSource, QUERY, pluginName, logger, importer).execute(sender);
        } else {
            logAndSendMessage(sender, pluginName + " conversion: database type '" + dbType + "' is not supported.");
        }
    }

    private PlayerAuth buildAuth(ResultSet rs, String name) throws SQLException {
        HashedPassword password = ConverterUtils.buildHashedPassword(
            rs.getString("hashed_password"), rs.getString("salt"), rs.getString("algo"),
            name, argonAlgo, pluginName, logger);
        if (password == null) {
            return null;
        }
        ImportDates dates = readDates(rs);
        return buildPlayerAuth(name, rs.getString("last_nickname"), password, rs.getString("ip"),
            rs.getString("email"), dates.registrationDate, dates.lastLogin, rs.getString("secret"),
            rs.getString("uuid"), rs.getString("premium_uuid"));
    }

    /**
     * Maps the common account columns onto a {@link PlayerAuth}. Shared by converters whose row layouts
     * differ only in column names and the optional email: a null email leaves the field unset, and null
     * UUID strings parse to null, preserving the previous per-converter builder chains.
     *
     * @param name the lowercase account name
     * @param realName the original account name, or null
     * @param password the imported password hash
     * @param lastIp the last used IP, or null
     * @param email the email address, or null
     * @param registrationDate the registration timestamp
     * @param lastLogin the last login timestamp, or null
     * @param totpKey the TOTP secret, or null
     * @param uuid the stored player UUID, or null
     * @param premiumUuid the stored premium UUID, or null
     * @return the mapped account
     */
    protected static PlayerAuth buildPlayerAuth(String name, String realName, HashedPassword password,
                                                String lastIp, String email, long registrationDate,
                                                Long lastLogin, String totpKey, String uuid, String premiumUuid) {
        return PlayerAuth.builder()
            .name(name)
            .realName(realName)
            .password(password)
            .lastIp(lastIp)
            .email(email)
            .registrationDate(registrationDate)
            .lastLogin(lastLogin)
            .totpKey(totpKey)
            .uuid(UuidUtils.parseUuidSafely(uuid))
            .premiumUuid(UuidUtils.parseUuidSafely(premiumUuid))
            .build();
    }

    /**
     * Reads the registration and last-login timestamps, whose storage differs between plugins.
     *
     * @param rs the current result row
     * @return the dates to import
     * @throws SQLException on a database error
     */
    protected abstract ImportDates readDates(ResultSet rs) throws SQLException;

    /** Registration time and optional last-login time of an account. */
    protected static final class ImportDates {

        private final long registrationDate;
        private final Long lastLogin;

        protected ImportDates(long registrationDate, Long lastLogin) {
            this.registrationDate = registrationDate;
            this.lastLogin = lastLogin;
        }
    }
}
