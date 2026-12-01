package fr.xephi.authme.service;

import com.google.common.annotations.VisibleForTesting;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.hash.HashCode;
import com.google.common.hash.HashFunction;
import com.google.common.hash.Hasher;
import com.google.common.hash.Hashing;
import com.maxmind.db.CHMCache;
import com.maxmind.db.Reader.FileMode;
import com.maxmind.geoip2.DatabaseReader;
import com.maxmind.geoip2.exception.AddressNotFoundException;
import com.maxmind.geoip2.exception.GeoIp2Exception;
import com.maxmind.geoip2.model.AbstractCountryResponse;
import com.maxmind.geoip2.record.Country;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.initialization.DataFolder;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.ProtectionSettings;
import fr.xephi.authme.util.FileUtils;

import javax.inject.Inject;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

public class GeoIpService {

    private static final String LICENSE =
        "[LICENSE] This product includes GeoLite2 data created by MaxMind, available at https://www.maxmind.com";
    private static final String DATABASE_NAME = "GeoLite2-Country";
    private static final String DATABASE_FILE = DATABASE_NAME + ".mmdb";
    private static final String DATABASE_TMP_FILE = DATABASE_FILE + ".tmp";
    private static final String ARCHIVE_FILE = DATABASE_FILE + ".gz";
    private static final String ARCHIVE_URL =
        "https://updates.maxmind.com/geoip/databases/" + DATABASE_NAME + "/update";
    private static final int UPDATE_INTERVAL_DAYS = 30;
    // Bound the MaxMind download so a stalled connection cannot wedge the async update task
    private static final int CONNECTION_TIMEOUT_MS = 5000;
    // MD5 is 128 bits, i.e. 32 hexadecimal characters
    private static final Pattern CHECKSUM_PATTERN = Pattern.compile("[0-9a-fA-F]{32}");
    // Upper bound for the addresses remembered as having no known country
    private static final int MAX_NEGATIVE_CACHE_SIZE = 256;
    // Upper bound for addresses with a resolved country
    private static final int MAX_POSITIVE_CACHE_SIZE = 512;
    // Refresh resolved countries periodically so long-lived servers do not serve stale values forever
    private static final long POSITIVE_CACHE_TTL_SECONDS = 60L * 60L;
    // Pause after a failed download so a transient outage heals without a restart, but lookups never
    // trigger a download on every login
    private static final long RETRY_COOLDOWN_MS = 10 * 60 * 1000L;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(GeoIpService.class);
    private final Path dataFile;
    private final BukkitService bukkitService;
    private final Settings settings;

    // Addresses without a known country in the current database, cleared when a new reader is installed
    private final Cache<InetAddress, Boolean> unknownCountries = CacheBuilder.newBuilder()
        .maximumSize(MAX_NEGATIVE_CACHE_SIZE)
        .build();
    // Resolved countries, bounded and expiring so repeated logins skip the reader without unbounded growth
    private final Cache<InetAddress, Country> knownCountries = CacheBuilder.newBuilder()
        .maximumSize(MAX_POSITIVE_CACHE_SIZE)
        .expireAfterWrite(POSITIVE_CACHE_TTL_SECONDS, TimeUnit.SECONDS)
        .build();

    // Guards initialization decisions and the atomic reader swap; never held during a database load
    private final Object stateLock = new Object();
    private volatile DatabaseReader databaseReader;
    private volatile boolean downloading;
    private volatile long retryNotBefore;

    @Inject
    public GeoIpService(@DataFolder File dataFolder, BukkitService bukkitService, Settings settings) {
        this(dataFolder, bukkitService, settings, null);
        // Fires download of recent data or the initialization of the look-up service
        isDataAvailable();
    }

    @VisibleForTesting
    GeoIpService(@DataFolder File dataFolder, BukkitService bukkitService, Settings settings, DatabaseReader reader) {
        this.bukkitService = bukkitService;
        this.settings = settings;
        this.dataFile = dataFolder.toPath().resolve(DATABASE_FILE);
        this.databaseReader = reader;
    }

    /** Checks whether the local database is usable, scheduling a download when absent or old. */
    private boolean isDataAvailable() {
        // If this feature is disabled or an update download is in progress, stop
        if (!settings.getProperty(ProtectionSettings.ENABLE_GEOIP) || downloading) {
            return false;
        }
        // The reader is volatile and never reset to null: skip the lock once it is available
        return databaseReader != null || initializeDatabase();
    }

    /** Decides whether to load the local database, then loads it outside the lock. */
    private boolean initializeDatabase() {
        boolean loadLocalDatabase = false;
        synchronized (stateLock) {
            if (databaseReader != null) {
                return true;
            }
            if (downloading) {
                return false;
            }
            if (Files.exists(dataFile)) {
                try {
                    FileTime lastModifiedTime = Files.getLastModifiedTime(dataFile);
                    if (Duration.between(lastModifiedTime.toInstant(), Instant.now()).toDays() <= UPDATE_INTERVAL_DAYS) {
                        // Claim the load so concurrent lookups skip it; the heavy build runs outside the lock
                        downloading = true;
                        loadLocalDatabase = true;
                    } else {
                        logger.debug("GEO IP database is older than " + UPDATE_INTERVAL_DAYS + " Days");
                    }
                } catch (IOException ioEx) {
                    logger.logException("Failed to load GeoLiteAPI database", ioEx);
                    return false;
                }
            }
            if (!loadLocalDatabase) {
                // File is outdated, missing or unreadable - download it on a cached Bukkit thread
                scheduleDownload();
                return false;
            }
        }
        // Build and publish the reader without holding the lock: FileMode.MEMORY maps the whole database
        try {
            startReading();
            return true;
        } catch (IOException | RuntimeException ex) {
            logger.logException("Failed to load GeoLiteAPI database", ex);
            synchronized (stateLock) {
                // Release the claim so a later lookup can retry instead of staying disabled
                downloading = false;
            }
            return false;
        }
    }

    /** Schedules an asynchronous download unless the retry cooldown is still active. */
    private void scheduleDownload() {
        if (System.currentTimeMillis() < retryNotBefore) {
            return;
        }
        downloading = true;
        try {
            bukkitService.runTaskAsynchronously(this::updateDatabase);
        } catch (RuntimeException e) {
            // A rejected task would otherwise leave every lookup blocked until a restart
            downloading = false;
            retryNotBefore = System.currentTimeMillis() + RETRY_COOLDOWN_MS;
            logger.logException("Could not schedule GEO IP database download", e);
        }
    }

    /** Tries to update the database by downloading a new version from the website. */
    private void updateDatabase() {
        logger.info("Downloading GEO IP database, because the old database is older than "
            + UPDATE_INTERVAL_DAYS + " days or doesn't exist");

        Path downloadFile = null, tempFile = null;
        try {
            // download database to temporarily location
            downloadFile = Files.createTempFile(ARCHIVE_FILE, null);
            tempFile = Files.createTempFile(DATABASE_TMP_FILE, null);
            Instant lastModified = Files.exists(dataFile)
                ? Files.getLastModifiedTime(dataFile).toInstant()
                : null;
            String expectedChecksum = downloadDatabaseArchive(lastModified, downloadFile);
            if (expectedChecksum == null) {
                logger.info("There is no newer GEO IP database uploaded to MaxMind. Using the old one for now.");
                startReading();
                return;
            }

            // tar extract database and copy to target destination
            extractDatabase(downloadFile, tempFile);

            // MD5 checksum verification
            //noinspection deprecation
            verifyChecksum(Hashing.md5(), tempFile, expectedChecksum);

            Files.copy(tempFile, dataFile, StandardCopyOption.REPLACE_EXISTING);

            logger.info("Successfully downloaded new GEO IP database to " + dataFile);
            startReading();
        } catch (IOException | RuntimeException ioEx) {
            // Unchecked failures must also clear the downloading flag, or lookups stay disabled until restart
            logger.logException("Could not download GeoLiteAPI database", ioEx);
            // Retry after the cooldown instead of staying disabled until the next restart
            retryNotBefore = System.currentTimeMillis() + RETRY_COOLDOWN_MS;
            downloading = false;
        } finally {
            // clean up
            deleteIfPresent(downloadFile);
            deleteIfPresent(tempFile);
        }
    }

    private static void deleteIfPresent(Path file) {
        if (file != null) {
            FileUtils.delete(file.toFile());
        }
    }

    /** Builds a reader from the local database and installs it atomically. */
    private void startReading() throws IOException {
        // FileMode.MEMORY maps the whole database: build outside the lock so lookups keep flowing
        DatabaseReader fresh = new DatabaseReader.Builder(dataFile.toFile())
            .withCache(new CHMCache())
            .fileMode(FileMode.MEMORY)
            .build();
        installReader(fresh);
    }

    /** Atomically publishes a fully built reader, closes the previous one exactly once and clears both caches. */
    @VisibleForTesting
    void installReader(DatabaseReader reader) {
        DatabaseReader previous;
        synchronized (stateLock) {
            previous = databaseReader;
            databaseReader = reader;
            // The data changed: cached (and previously unknown) addresses must be resolved again
            unknownCountries.invalidateAll();
            knownCountries.invalidateAll();
        }
        closeQuietly(previous);
        downloading = false;
        logger.info(LICENSE);
    }

    private void closeQuietly(DatabaseReader reader) {
        if (reader == null) {
            return;
        }
        try {
            reader.close();
        } catch (IOException e) {
            logger.warning("Failed to close the previous GEO IP database reader");
        }
    }

    /**
     * Downloads the archive to the destination if newer than the local version, returning its MD5.
     *
     * @return null if there is no update, otherwise the MD5 hash of the downloaded archive
     */
    private String downloadDatabaseArchive(Instant lastModified, Path destination) throws IOException {
        HttpURLConnection connection = openConnection(lastModified);
        if (connection == null) {
            return null;
        }

        try {
            int responseCode = connection.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_NOT_MODIFIED) {
                //we already have the newest version
                return null;
            }
            if (responseCode != HttpURLConnection.HTTP_OK) {
                // Anything else (e.g. bad credentials, rate limit or server error) is not a database archive
                throw new IOException("Failed to download GEO IP database: MaxMind responded with HTTP " + responseCode);
            }

            Instant modifiedDate = parseModifiedDate(connection.getHeaderField("Last-Modified"));
            try (InputStream in = connection.getInputStream()) {
                Files.copy(in, destination, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.setLastModifiedTime(destination, FileTime.from(modifiedDate));
            return connection.getHeaderField("X-Database-MD5");
        } finally {
            // Release the connection socket on every path
            connection.disconnect();
        }
    }

    /** Parses the Last-Modified header into a checked failure instead of an unchecked date exception. */
    private static Instant parseModifiedDate(String rawModifiedDate) throws IOException {
        if (rawModifiedDate == null) {
            throw new IOException("Missing Last-Modified header in MaxMind response");
        }
        try {
            return Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(rawModifiedDate));
        } catch (DateTimeException e) {
            throw new IOException("Invalid Last-Modified header in MaxMind response: " + rawModifiedDate, e);
        }
    }

    /** Opens the authenticated download connection with the last modification date, when known. */
    private HttpURLConnection openConnection(Instant lastModified) throws IOException {
        String clientId = settings.getProperty(ProtectionSettings.MAXMIND_API_CLIENT_ID);
        String licenseKey = settings.getProperty(ProtectionSettings.MAXMIND_API_LICENSE_KEY);
        if (clientId == null || clientId.isEmpty() || licenseKey == null || licenseKey.isEmpty()) {
            logger.warning("No MaxMind credentials found in the configuration file!"
                + " GeoIp protections will be disabled.");
            return null;
        }

        HttpURLConnection connection = (HttpURLConnection) new URL(ARCHIVE_URL).openConnection();
        configureConnection(connection);
        String basicAuth = "Basic " + Base64.getEncoder().encodeToString((clientId + ":" + licenseKey).getBytes(StandardCharsets.UTF_8));
        connection.setRequestProperty("Authorization", basicAuth);

        if (lastModified != null) {
            // Only download if we actually need a newer version - this field is specified in GMT zone
            ZonedDateTime zonedTime = lastModified.atZone(ZoneId.of("GMT"));
            connection.addRequestProperty("If-Modified-Since", DateTimeFormatter.RFC_1123_DATE_TIME.format(zonedTime));
        }
        return connection;
    }

    /** Applies bounded connect and read timeouts before any network I/O is performed. */
    private static void configureConnection(HttpURLConnection connection) {
        connection.setConnectTimeout(CONNECTION_TIMEOUT_MS);
        connection.setReadTimeout(CONNECTION_TIMEOUT_MS);
    }

    /** Hashes the file in chunks and compares it with the validated header value. */
    private void verifyChecksum(HashFunction function, Path file, String expectedChecksum) throws IOException {
        if (expectedChecksum == null || !CHECKSUM_PATTERN.matcher(expectedChecksum).matches()) {
            throw new IOException("Invalid or missing MaxMind checksum header");
        }
        Hasher hasher = function.newHasher();
        byte[] buffer = new byte[8192];
        try (InputStream in = Files.newInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                hasher.putBytes(buffer, 0, read);
            }
        }
        HashCode actualHash = hasher.hash();
        if (!actualHash.equals(HashCode.fromString(expectedChecksum))) {
            throw new IOException("GEO IP Checksum verification failed. "
                + "Expected: " + expectedChecksum + "Actual:" + actualHash);
        }
    }

    /** Extracts the gzipped database into outputFile, preserving the archive timestamp. */
    private void extractDatabase(Path inputFile, Path outputFile) throws IOException {
        // .gz -> gzipped file
        try (GZIPInputStream gzipIn = new GZIPInputStream(
                new BufferedInputStream(Files.newInputStream(inputFile)))) {

            // found the database file and copy file
            Files.copy(gzipIn, outputFile, StandardCopyOption.REPLACE_EXISTING);

            // update the last modification date to be same as in the archive
            Files.setLastModifiedTime(outputFile, Files.getLastModifiedTime(inputFile));
        }
    }

    /** Gets the ISO country code, "LOCALHOST" for local addresses or "--" when unavailable. */
    public String getCountryCode(String ip) {
        return getCountryValue(ip, Country::getIsoCode, "--", "LOCALHOST");
    }

    /** Gets the country name, "LocalHost" for local addresses or "N/A" when unavailable. */
    public String getCountryName(String ip) {
        return getCountryValue(ip, Country::getName, "N/A", "LocalHost");
    }

    private String getCountryValue(String ip, Function<Country, String> extractor, String fallback,
                                   String localAddressValue) {
        // Resolve once: the locality check and the database lookup used to allocate two InetAddress
        // objects per lookup (and could block twice on DNS for a hostname).
        InetAddress address;
        try {
            address = InetAddress.getByName(ip);
        } catch (UnknownHostException e) {
            // Ignore invalid ip addresses; the legacy database reported '--' / 'N/A' for these
            return fallback;
        }

        if (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
            || isIpv6UniqueSiteLocal(address)) {
            return localAddressValue;
        }
        if (!isDataAvailable()) {
            return fallback;
        }

        // Resolved countries are reused until expiry or a new reader is installed
        Country known = knownCountries.getIfPresent(address);
        if (known != null) {
            return extractor.apply(known);
        }
        // A miss for the current database cannot change until a new reader is installed
        if (unknownCountries.getIfPresent(address) != null) {
            return fallback;
        }
        try {
            AbstractCountryResponse response = databaseReader.country(address);
            // Reader.getCountry() can be null for unknown addresses
            Country country = response == null ? null : response.getCountry();
            if (country == null) {
                unknownCountries.put(address, Boolean.TRUE);
                return fallback;
            }
            knownCountries.put(address, country);
            return extractor.apply(country);
        } catch (AddressNotFoundException notFound) {
            unknownCountries.put(address, Boolean.TRUE);
        } catch (GeoIp2Exception | IOException ioEx) {
            logger.logException("Cannot lookup country for " + ip + " at GEO IP database", ioEx);
        }

        return fallback;
    }

    private static boolean isIpv6UniqueSiteLocal(InetAddress address) {
        if (!(address instanceof Inet6Address)) {
            return false;
        }
        int firstByte = address.getAddress()[0] & 0xFF;
        return firstByte == 0xFC || firstByte == 0xFD;
    }
}
