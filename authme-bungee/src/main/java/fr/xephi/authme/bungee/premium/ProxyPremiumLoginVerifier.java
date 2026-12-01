package fr.xephi.authme.bungee.premium;

import javax.crypto.Cipher;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UnsupportedEncodingException;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ProxyPremiumLoginVerifier {

    private static final String HAS_JOINED_URL =
        "https://sessionserver.mojang.com/session/minecraft/hasJoined";
    private static final Pattern UUID_PATTERN =
        Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F]{32})\"");
    private static final long VERIFIED_TTL_MS = 60_000L;
    private static final long PENDING_TTL_MS = 30_000L;
    private static final long SWEEP_INTERVAL_MS = 1_000L;
    private static final int MAX_PENDING_VERIFICATIONS = 256;
    private static final int MAX_VERIFIED_SESSIONS = 256;

    private final KeyPair rsaKeyPair;
    private final SecureRandom secureRandom;
    private final Consumer<String> warningLogger;
    private static final int VERIFICATION_THREADS = 4;
    private static final int VERIFICATION_QUEUE_CAPACITY = 64;
    private static final long SHUTDOWN_AWAIT_MS = 250L;

    private final ExecutorService verificationExecutor;
    private final Set<CompletableFuture<Optional<UUID>>> outstanding = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, PendingVerification> pending = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, VerifiedSession> verified = new ConcurrentHashMap<>();
    private volatile boolean shuttingDown;

    private final LongSupplier clock;
    private long lastSweepAt;
    private boolean swept;

    ProxyPremiumLoginVerifier(String threadName, Consumer<String> warningLogger) {
        this(threadName, warningLogger, System::currentTimeMillis);
    }

    ProxyPremiumLoginVerifier(String threadName, Consumer<String> warningLogger, LongSupplier clock) {
        this.clock = clock;
        this.warningLogger = warningLogger;
        this.secureRandom = new SecureRandom();
        // Bounded: each task blocks on a Mojang HTTP call, so an unbounded queue lets a handshake flood starve
        // real logins. A full queue rejects the verification (see completeVerification).
        this.verificationExecutor = new ThreadPoolExecutor(VERIFICATION_THREADS, VERIFICATION_THREADS, 0L,
            TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(VERIFICATION_QUEUE_CAPACITY), r -> {
                Thread thread = new Thread(r, threadName);
                thread.setDaemon(true);
                return thread;
            });
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(1024, secureRandom);
            this.rsaKeyPair = gen.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("RSA algorithm not available", e);
        }
    }

    PublicKey getPublicKey() {
        return rsaKeyPair.getPublic();
    }

    /** Drops expired entries, at most once per interval: a handshake flood must not cost O(n) per connection. */
    private synchronized void sweepIfDue(long now) {
        if (swept && now - lastSweepAt < SWEEP_INTERVAL_MS) {
            return;
        }
        swept = true;
        lastSweepAt = now;
        pending.entrySet().removeIf(entry -> now - entry.getValue().startedAt() > PENDING_TTL_MS);
        verified.values().removeIf(session -> now - session.verifiedAt() > VERIFIED_TTL_MS);
    }

    byte[] startVerification(String connectionKey, String username, UUID playerUuid, boolean pendingPremiumEnrollment) {
        long now = clock.getAsLong();
        sweepIfDue(now);
        if (pending.size() >= MAX_PENDING_VERIFICATIONS) {
            pending.entrySet().stream()
                .min(Comparator.comparingLong(entry -> entry.getValue().startedAt()))
                .map(Map.Entry::getKey)
                .ifPresent(pending::remove);
            warningLogger.accept("Too many pending proxy premium verifications; evicting the oldest handshake");
        }
        verified.remove(normalize(username));
        byte[] verifyToken = new byte[4];
        secureRandom.nextBytes(verifyToken);
        pending.put(connectionKey,
            new PendingVerification(username, playerUuid, verifyToken, now, pendingPremiumEnrollment));
        return verifyToken;
    }

    boolean hasPending(String connectionKey) {
        return pending.containsKey(connectionKey);
    }

    /** Atomically takes a handshake so a duplicated packet cannot start a second verification. */
    PendingVerification claimPending(String connectionKey) {
        return pending.remove(connectionKey);
    }

    String getPendingUsername(String connectionKey) {
        PendingVerification pendingVerification = pending.get(connectionKey);
        return pendingVerification != null ? pendingVerification.username() : null;
    }

    UUID getPendingPlayerUuid(String connectionKey) {
        PendingVerification pendingVerification = pending.get(connectionKey);
        return pendingVerification != null ? pendingVerification.playerUuid() : null;
    }

    boolean isPendingPremiumEnrollment(String connectionKey) {
        PendingVerification pendingVerification = pending.get(connectionKey);
        return pendingVerification != null && pendingVerification.pendingPremiumEnrollment();
    }

    void cleanupPending(String connectionKey) {
        pending.remove(connectionKey);
    }

    byte[] decryptData(byte[] encrypted) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.DECRYPT_MODE, rsaKeyPair.getPrivate());
        return cipher.doFinal(encrypted);
    }

    CompletableFuture<Optional<UUID>> completeVerification(
        String connectionKey, byte[] sharedSecret, byte[] encryptedVerifyToken) {
        return completeVerification(pending.remove(connectionKey), sharedSecret, encryptedVerifyToken);
    }

    CompletableFuture<Optional<UUID>> completeVerification(
        PendingVerification pendingVerification, byte[] sharedSecret, byte[] encryptedVerifyToken) {
        if (pendingVerification == null || clock.getAsLong() - pendingVerification.startedAt() > PENDING_TTL_MS) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        try {
            return supplyVerification(pendingVerification, sharedSecret, encryptedVerifyToken);
        } catch (RejectedExecutionException e) {
            warningLogger.accept("Proxy premium verification rejected for '" + pendingVerification.username()
                + "': too many pending verifications");
            return CompletableFuture.completedFuture(Optional.empty());
        }
    }

    private CompletableFuture<Optional<UUID>> supplyVerification(
        PendingVerification pendingVerification, byte[] sharedSecret, byte[] encryptedVerifyToken) {
        CompletableFuture<Optional<UUID>> future = CompletableFuture.supplyAsync(() -> {
            try {
                byte[] decryptedToken = decryptData(encryptedVerifyToken);
                if (!Arrays.equals(decryptedToken, pendingVerification.verifyToken())) {
                    warningLogger.accept("Proxy premium verification failed for '" + pendingVerification.username()
                        + "': verify token mismatch");
                    return Optional.empty();
                }
                String serverHash = computeServerHash(sharedSecret);
                return hasJoined(pendingVerification.username(), serverHash);
            } catch (Exception e) {
                warningLogger.accept("Proxy premium verification failed for '" + pendingVerification.username()
                    + "': " + e.getMessage());
                return Optional.empty();
            }
        }, verificationExecutor);
        // Track every returned future so shutdown can break the wait of a login whose queued task gets discarded.
        outstanding.add(future);
        future.whenComplete((result, error) -> outstanding.remove(future));
        if (shuttingDown) {
            // shutdown may have swept the set between task submission and registration above.
            future.completeExceptionally(cancelled());
        }
        return future;
    }

    private static CancellationException cancelled() {
        return new CancellationException("Proxy premium verifier shut down");
    }

    void storeVerified(String username, UUID mojangUuid) {
        long now = clock.getAsLong();
        // A verified player who disconnects before perform.login is sent is never looked up again: sweep them here.
        sweepIfDue(now);
        if (verified.size() >= MAX_VERIFIED_SESSIONS) {
            verified.entrySet().stream()
                .min(Comparator.comparingLong(entry -> entry.getValue().verifiedAt()))
                .map(Map.Entry::getKey)
                .ifPresent(verified::remove);
            warningLogger.accept("Too many verified proxy premium sessions; evicting the oldest session");
        }
        verified.put(normalize(username), new VerifiedSession(mojangUuid, now));
    }

    UUID getVerifiedUuid(String username) {
        String normalizedName = normalize(username);
        VerifiedSession verifiedSession = verified.get(normalizedName);
        if (verifiedSession == null) {
            return null;
        }
        if (clock.getAsLong() - verifiedSession.verifiedAt() > VERIFIED_TTL_MS) {
            verified.remove(normalizedName, verifiedSession);
            return null;
        }
        return verifiedSession.mojangUuid();
    }

    void clearVerified(String username) {
        verified.remove(normalize(username));
    }

    void shutdown() {
        shuttingDown = true;
        verificationExecutor.shutdown();
        try {
            if (!verificationExecutor.awaitTermination(SHUTDOWN_AWAIT_MS, TimeUnit.MILLISECONDS)) {
                verificationExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            verificationExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        // Tasks dropped by shutdownNow never run, so their supplyAsync futures would never complete.
        for (CompletableFuture<Optional<UUID>> future : outstanding) {
            future.completeExceptionally(cancelled());
        }
        outstanding.clear();
        pending.clear();
        verified.clear();
    }

    /** Shared name normalizer for the Bungee premium package; keep it here so callers agree on casing. */
    static String normalize(String username) {
        return username.toLowerCase(Locale.ROOT);
    }

    private String computeServerHash(byte[] sharedSecret) throws NoSuchAlgorithmException {
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        sha1.update(sharedSecret);
        sha1.update(rsaKeyPair.getPublic().getEncoded());
        return new BigInteger(sha1.digest()).toString(16);
    }

    private Optional<UUID> hasJoined(String username, String serverHash) {
        try {
            HttpURLConnection connection = openGet(HAS_JOINED_URL + "?username=" + urlEncode(username) + "&serverId=" + serverHash);
            try {
                int code = connection.getResponseCode();
                if (code == HttpURLConnection.HTTP_NO_CONTENT || code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return Optional.empty();
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    warningLogger.accept("Mojang hasJoined returned " + code + " for '" + username + "'");
                    return Optional.empty();
                }
                return parseUuid(readBody(connection), username);
            } finally {
                connection.disconnect();
            }
        } catch (IOException e) {
            warningLogger.accept("Failed to contact Mojang session server for '" + username + "': " + e.getMessage());
            return Optional.empty();
        }
    }

    /** The name comes from a client packet: encode it so it cannot add query parameters. */
    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpURLConnection openGet(String urlString) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlString).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        return connection;
    }

    private Optional<UUID> parseUuid(String body, String username) {
        Matcher matcher = UUID_PATTERN.matcher(body);
        if (!matcher.find()) {
            return Optional.empty();
        }
        String raw = matcher.group(1);
        String dashed = raw.substring(0, 8) + "-" + raw.substring(8, 12) + "-"
            + raw.substring(12, 16) + "-" + raw.substring(16, 20) + "-" + raw.substring(20);
        try {
            return Optional.of(UUID.fromString(dashed));
        } catch (IllegalArgumentException e) {
            warningLogger.accept("Mojang returned an unparseable UUID for '" + username + "': " + raw);
            return Optional.empty();
        }
    }

    private static String readBody(HttpURLConnection connection) throws IOException {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }
        return builder.toString();
    }

    record PendingVerification(
        String username, UUID playerUuid, byte[] verifyToken, long startedAt, boolean pendingPremiumEnrollment) {
    }

    private record VerifiedSession(UUID mojangUuid, long verifiedAt) {
    }
}
