package fr.xephi.authme.datasource;

import ch.jalu.datasourcecolumns.data.DataSourceValue;
import ch.jalu.datasourcecolumns.data.DataSourceValueImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.util.concurrent.ListeningExecutorService;
import com.google.common.util.concurrent.MoreExecutors;
import com.google.common.util.concurrent.Striped;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.util.Utils;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Lock;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class CacheDataSource implements DataSource, SqlConnectionSource {

    /** Upper bound for the auth cache; a miss simply reloads from the underlying data source. */
    static final int MAX_CACHED_AUTHS = 10_000;

    /** Fixed number of threads used for asynchronous cache reloads (each may perform blocking SQL). */
    static final int CACHE_RELOAD_THREADS = 4;
    /** Bounds pending reloads so a slow data source cannot cause unbounded thread/queue growth. */
    static final int CACHE_RELOAD_QUEUE_CAPACITY = 64;
    /** Seconds given to in-flight reloads to finish on close before they are interrupted. */
    static final long CLOSE_TIMEOUT_SECONDS = 5;
    /** Number of lock stripes guarding per-key cache loads and writes. */
    private static final int KEY_LOCK_STRIPES = 64;

    private static final ConsoleLogger LOGGER = ConsoleLoggerFactory.get(CacheDataSource.class);
    private static final AtomicBoolean VIRTUAL_THREAD_FAILURE_LOGGED = new AtomicBoolean();

    private final DataSource source;
    private final PlayerCache playerCache;
    private final LoadingCache<String, Optional<PlayerAuth>> cachedAuths;
    /**
     * Serializes, per key, a database read that fills the cache with the write that changes that row
     * and its invalidation. Without this, a load started before a save could store the pre-save row
     * after the save has already invalidated the entry, and that stale row would live for minutes.
     */
    private final Striped<Lock> keyLocks = Striped.lock(KEY_LOCK_STRIPES);
    private final ListeningExecutorService executorService;
    private final long closeTimeoutSeconds;
    private final AtomicBoolean closed = new AtomicBoolean();

    public CacheDataSource(DataSource source, PlayerCache playerCache) {
        this(source, playerCache, false);
    }

    /**
     * Constructor for CacheDataSource.
     *
     * @param source the source
     * @param playerCache the player cache
     * @param useVirtualThreads whether to attempt the use of virtual threads
     */
    public CacheDataSource(DataSource source, PlayerCache playerCache, boolean useVirtualThreads) {
        this(source, playerCache, createExecutorService(useVirtualThreads, Executors.class), CLOSE_TIMEOUT_SECONDS);
    }

    /**
     * Constructor with an injected reload executor and close timeout (tests and custom wiring).
     *
     * @param source the source
     * @param playerCache the player cache
     * @param executorService the executor running asynchronous reloads
     * @param closeTimeoutSeconds seconds to wait for reloads to finish on close, before forcing them to stop
     */
    CacheDataSource(DataSource source, PlayerCache playerCache, ListeningExecutorService executorService,
                    long closeTimeoutSeconds) {
        this.source = source;
        this.playerCache = playerCache;
        this.executorService = executorService;
        this.closeTimeoutSeconds = closeTimeoutSeconds;

        cachedAuths = CacheBuilder.newBuilder()
            // Expiry instead of refresh-after-write: Guava stores an async refresh result after the
            // refresh finishes, outside any key lock, so it could resurrect a pre-write row. A
            // synchronous reload on the next access is always stored under the key lock.
            .expireAfterWrite(5, TimeUnit.MINUTES)
            .expireAfterAccess(15, TimeUnit.MINUTES)
            .maximumSize(MAX_CACHED_AUTHS)
            .build(new CacheLoader<String, Optional<PlayerAuth>>() {
                @Override
                public Optional<PlayerAuth> load(String key) {
                    return Optional.ofNullable(source.getAuth(key));
                }
            });
    }

    /**
     * Loads or reads one entry while holding its key lock, so the database read and the store of its
     * result are one unit with respect to writes to the same key. Guava stores a loaded value after the
     * loader returns, so the lock must cover the call to {@code getUnchecked}, not only the loader.
     */
    private Optional<PlayerAuth> loadLocked(String key) {
        Lock lock = keyLocks.get(key);
        lock.lock();
        try {
            return cachedAuths.getUnchecked(key);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Creates the bounded executor for asynchronous cache reloads. Each reload may block on SQL, so
     * neither the thread count nor the pending-task queue may grow without limit. A saturated queue
     * rejects extra work, which the cache loader handles by loading synchronously on the caller.
     *
     * @return the bounded thread pool
     */
    static ThreadPoolExecutor createBoundedExecutor() {
        return new ThreadPoolExecutor(
            CACHE_RELOAD_THREADS, CACHE_RELOAD_THREADS, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(CACHE_RELOAD_QUEUE_CAPACITY),
            new ThreadFactoryBuilder()
                .setDaemon(true)
                .setNameFormat("AuthMe-CacheLoader-%d")
                .build(),
            new ThreadPoolExecutor.AbortPolicy());
    }

    // Adapted from HaHaWTH/AuthMeReReloaded: virtual-thread cache executor.
    /**
     * Creates the executor for asynchronous cache reloads. Kept static and package-private so the
     * fallback can be tested without depending on the JDK version of the test JVM.
     *
     * @param useVirtualThreads whether a virtual-thread executor should be attempted
     * @param executorsClass the class to inspect reflectively (Executors.class in production)
     * @return the listening executor service
     */
    static ListeningExecutorService createExecutorService(
            boolean useVirtualThreads, Class<?> executorsClass) {
        if (useVirtualThreads) {
            try {
                Method method = executorsClass.getMethod("newVirtualThreadPerTaskExecutor");
                ExecutorService executor = (ExecutorService) method.invoke(null);
                return MoreExecutors.listeningDecorator(executor);
            } catch (ReflectiveOperationException | RuntimeException e) {
                // Java < 21 or a restricted JDK: log once, then fall back to the bounded pool.
                if (VIRTUAL_THREAD_FAILURE_LOGGED.compareAndSet(false, true)) {
                    LOGGER.logException("Unable to invoke Executors.newVirtualThreadPerTaskExecutor()"
                        + " for cache reloads; using bounded thread pool instead", e);
                }
            }
        }
        return MoreExecutors.listeningDecorator(createBoundedExecutor());
    }

    /**
     * Returns the live, mutable auth cache backing this data source. Callers can add, remove and
     * refresh entries, so this should stay limited to tests and integration code; use
     * {@link #cachedAuthSize()} for read-only statistics.
     *
     * @return the mutable loading cache of cached auths
     */
    public LoadingCache<String, Optional<PlayerAuth>> getCachedAuths() {
        return cachedAuths;
    }

    /**
     * Returns the number of auth entries currently held in the cache.
     *
     * @return current cache size
     */
    public long cachedAuthSize() {
        return cachedAuths.size();
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * Applies a cache change only when the underlying data source update succeeded. On failure the
     * entry is dropped instead, because the cache may no longer reflect the database state.
     */
    private boolean updateCacheOnSuccess(BooleanSupplier write, String key, Consumer<String> cacheChange) {
        if (key == null) {
            return write.getAsBoolean();
        }
        Lock lock = keyLocks.get(key);
        lock.lock();
        try {
            boolean succeeded = write.getAsBoolean();
            if (succeeded) {
                cacheChange.accept(key);
            } else {
                cachedAuths.invalidate(key);
            }
            return succeeded;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void reload() {
        // The backing store may have changed wholesale; cached auths must not outlive a reload.
        withAllKeyLocks(() -> {
            source.reload();
            cachedAuths.invalidateAll();
        });
    }

    /**
     * Runs a whole-cache change while holding every key stripe. Stripes are taken in ascending index
     * order, the same order {@link Striped#bulkGet} uses, so this cannot deadlock with per-key work.
     * Any load that started before the change is blocked until it finishes, so it cannot store a
     * pre-change row afterwards.
     */
    private void withAllKeyLocks(Runnable change) {
        List<Lock> held = new ArrayList<>(KEY_LOCK_STRIPES);
        try {
            for (int i = 0; i < KEY_LOCK_STRIPES; i++) {
                Lock lock = keyLocks.getAt(i);
                lock.lock();
                held.add(lock);
            }
            change.run();
        } finally {
            for (Lock lock : held) {
                lock.unlock();
            }
        }
    }

    @Override
    public boolean isAuthAvailable(String user) {
        return getAuth(user) != null;
    }

    @Override
    public boolean isAuthAvailableCached(String user) {
        String key = normalize(user);
        Optional<PlayerAuth> cached = cachedAuths.getIfPresent(key);
        if (cached != null) {
            return cached.isPresent();
        }
        // Cold cache: join and teleport code runs on the server thread, so answer from what is known
        // and fill the entry on the reload executor instead of blocking on a JDBC round trip here.
        prefetchAuth(key);
        return false;
    }

    /** Loads the given cache key on the reload executor, if the pool accepts the task. */
    private void prefetchAuth(String key) {
        try {
            executorService.execute(() -> loadLocked(key));
        } catch (RejectedExecutionException e) {
            // Pool shut down or saturated: the next synchronous lookup loads the entry itself.
        }
    }

    @Override
    public HashedPassword getPassword(String user) {
        String key = normalize(user);
        Optional<PlayerAuth> auth = cachedAuths.getIfPresent(key);
        // A cached Optional.empty() is a known-absent user: do not query the source again.
        return auth != null ? auth.map(PlayerAuth::getPassword).orElse(null) : source.getPassword(key);
    }

    @Override
    public PlayerAuth getAuth(String user) {
        return loadLocked(normalize(user)).orElse(null);
    }

    @Override
    public boolean saveAuth(PlayerAuth auth) {
        return updateCacheOnSuccess(() -> source.saveAuth(auth), auth.getNickname(), cachedAuths::invalidate);
    }

    @Override
    public boolean saveAuthBatch(Collection<PlayerAuth> auths) {
        // Best-effort by contract: a false result may still have persisted some rows, so the caller
        // falls back to per-row writes. Every touched entry is dropped whatever the outcome, so no
        // partially persisted row can stay cached; the key locks keep concurrent loads out of the batch.
        List<String> keys = new ArrayList<>(auths.size());
        for (PlayerAuth auth : auths) {
            keys.add(normalize(auth.getNickname()));
        }
        List<Lock> locks = new ArrayList<>(keys.size());
        for (Lock lock : keyLocks.bulkGet(keys)) { // Guava returns the stripes in a deadlock-free order
            lock.lock();
            locks.add(lock);
        }
        try {
            boolean saved = source.saveAuthBatch(auths);
            for (String key : keys) {
                cachedAuths.invalidate(key);
            }
            return saved;
        } finally {
            for (Lock lock : locks) {
                lock.unlock();
            }
        }
    }

    @Override
    public boolean updatePassword(PlayerAuth auth) {
        return updateCacheOnSuccess(() -> source.updatePassword(auth), auth.getNickname(), cachedAuths::invalidate);
    }

    @Override
    public boolean updatePassword(String user, HashedPassword password) {
        String key = normalize(user);
        return updateCacheOnSuccess(() -> source.updatePassword(key, password), key, cachedAuths::invalidate);
    }

    @Override
    public boolean updateOnQuit(PlayerAuth auth) {
        String key = normalize(auth.getNickname());
        // The key lock keeps the snapshot below and the write in one unit: no load can fill the entry
        // between them. getAuth() would load a missing entry from the source, so only peek.
        Lock lock = keyLocks.get(key);
        lock.lock();
        try {
            Optional<PlayerAuth> cached = cachedAuths.getIfPresent(key);
            // Sources without a batched implementation inherit the composed default; either way the
            // delegate is entered once, so no per-column cache updates are layered on top of it.
            boolean updated = source.updateOnQuit(auth);
            if (updated) {
                removeCachedUnlessSameInstance(key, cached, auth);
            } else {
                cachedAuths.invalidate(key);
            }
            return updated;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean updateSession(PlayerAuth auth) {
        return updateCacheOnSuccess(() -> source.updateSession(auth), auth.getNickname(),
            key -> dropCachedEntryUnlessSameInstance(key, auth));
    }

    @Override
    public boolean updateQuitLoc(final PlayerAuth auth) {
        return updateCacheOnSuccess(() -> source.updateQuitLoc(auth), auth.getNickname(),
            key -> dropCachedEntryUnlessSameInstance(key, auth));
    }

    /**
     * The login and logout flows mutate the cached instance itself before persisting it: the cache then
     * already holds exactly what was written. For any other instance the entry is dropped and loaded
     * lazily on the next read; an eager refresh would cost a SELECT per call even when the player is
     * leaving and the entry is invalidated right afterwards, and would keep serving the old value meanwhile.
     */
    private void dropCachedEntryUnlessSameInstance(String key, PlayerAuth written) {
        removeCachedUnlessSameInstance(key, cachedAuths.getIfPresent(key), written);
    }

    /**
     * Drops the entry only when the earlier snapshot holds a different auth than the one written.
     * The stale snapshot is never written back, so a concurrent removal cannot be resurrected.
     */
    private void removeCachedUnlessSameInstance(String key, Optional<PlayerAuth> cached, PlayerAuth written) {
        if (cached != null && cached.isPresent() && cached.get() != written) {
            // Remove only the exact snapshot taken before the write; a concurrent loader replacement
            // wins and survives. Guava 21's asMap().computeIfPresent cannot return null: that leaves a
            // stale loading reference which makes the next getUnchecked throw. Write a temporary
            // marker instead and drop it with a conditional, per-segment atomic remove; any loader
            // value is a different instance and therefore survives.
            Optional<PlayerAuth> marker = Optional.empty();
            AtomicBoolean marked = new AtomicBoolean();
            cachedAuths.asMap().computeIfPresent(key, (k, live) -> {
                if (live != cached) {
                    return live;
                }
                marked.set(true);
                return marker;
            });
            if (marked.get()) {
                cachedAuths.asMap().remove(key, marker);
            }
        }
    }

    @Override
    public Set<String> getRecordsToPurge(long until) {
        return source.getRecordsToPurge(until);
    }

    @Override
    public boolean removeAuth(String name) {
        String key = normalize(name);
        return updateCacheOnSuccess(() -> source.removeAuth(key), key, cachedAuths::invalidate);
    }

    @Override
    public void closeConnection() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        // The source is closed only once no reload can still run against it: reloads that outlive the
        // timeout are interrupted, and the source is closed after a second bounded wait for them to unwind.
        executorService.shutdown();
        if (!awaitReloads()) {
            executorService.shutdownNow();
            awaitReloads();
        }
        cachedAuths.invalidateAll();
        source.closeConnection();
    }

    /** Waits up to the close timeout for the reload executor; false if it did not terminate in time. */
    private boolean awaitReloads() {
        try {
            return executorService.awaitTermination(closeTimeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            LOGGER.logException("Could not close executor service:", e);
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    public boolean updateEmail(final PlayerAuth auth) {
        return updateCacheOnSuccess(() -> source.updateEmail(auth), auth.getNickname(), cachedAuths::invalidate);
    }

    @Override
    public boolean updatePremiumUuid(PlayerAuth auth) {
        return updateCacheOnSuccess(() -> source.updatePremiumUuid(auth), auth.getNickname(),
            key -> cachedAuths.put(key, Optional.of(auth)));
    }

    @Override
    public List<String> getPremiumUsernames() {
        return source.getPremiumUsernames();
    }

    @Override
    public List<String> getAllAuthsByIp(String ip) {
        return source.getAllAuthsByIp(ip);
    }

    @Override
    public int countAuthsByEmail(String email) {
        return source.countAuthsByEmail(email);
    }

    @Override
    public void purgeRecords(Collection<String> banned) {
        // Purged accounts must not stay servable from the cache, so a concurrent load of one of them
        // has to finish before the delete and its invalidation run as a unit.
        List<String> keys = new ArrayList<>(banned.size());
        for (String name : banned) {
            keys.add(normalize(name));
        }
        List<Lock> locks = new ArrayList<>(keys.size());
        for (Lock lock : keyLocks.bulkGet(keys)) {
            lock.lock();
            locks.add(lock);
        }
        try {
            source.purgeRecords(banned);
            for (String key : keys) {
                cachedAuths.invalidate(key);
            }
        } finally {
            for (Lock lock : locks) {
                lock.unlock();
            }
        }
    }

    @Override
    public DataSourceType getType() {
        return source.getType();
    }

    @Override
    public Connection getConnection() throws SQLException {
        if (source instanceof SqlConnectionSource) {
            return ((SqlConnectionSource) source).getConnection();
        }
        throw new SQLException("The configured data source does not support raw SQL connections");
    }

    @Override
    public boolean isLogged(String user) {
        return source.isLogged(user);
    }

    @Override
    public void setLogged(final String user) {
        source.setLogged(normalize(user));
    }

    @Override
    public void setUnlogged(final String user) {
        source.setUnlogged(normalize(user));
    }

    @Override
    public boolean hasSession(final String user) {
        return source.hasSession(user);
    }

    @Override
    public void grantSession(final String user) {
        source.grantSession(user);
    }

    @Override
    public void revokeSession(final String user) {
        source.revokeSession(user);
    }

    @Override
    public void purgeLogged() {
        withAllKeyLocks(() -> {
            source.purgeLogged();
            cachedAuths.invalidateAll();
        });
    }

    @Override
    public int getAccountsRegistered() {
        return source.getAccountsRegistered();
    }

    @Override
    public boolean updateRealName(String user, String realName) {
        return updateCacheOnSuccess(() -> source.updateRealName(user, realName), normalize(user), cachedAuths::invalidate);
    }

    @Override
    public DataSourceValue<String> getEmail(String user) {
        // Normalized like getAuth: a mixed-case name must not create a second cache entry.
        PlayerAuth auth = getAuth(user);
        return auth != null ? DataSourceValueImpl.of(auth.getEmail()) : DataSourceValueImpl.unknownRow();
    }

    @Override
    public List<PlayerAuth> getAllAuths() {
        return source.getAllAuths();
    }

    @Override
    public List<String> getLoggedPlayersWithEmptyMail() {
        return playerCache.getCache().values().stream()
            .filter(auth -> Utils.isEmailEmpty(auth.getEmail()))
            .map(PlayerAuth::getRealName)
            .collect(Collectors.toList());
    }

    @Override
    public List<PlayerAuth> getRecentlyLoggedInPlayers() {
        return source.getRecentlyLoggedInPlayers();
    }

    @Override
    public boolean setTotpKey(String user, String totpKey) {
        return updateCacheOnSuccess(() -> source.setTotpKey(user, totpKey), normalize(user), cachedAuths::invalidate);
    }

    @Override
    public boolean enableTotpKey(String user, String totpKey) {
        return updateCacheOnSuccess(() -> source.enableTotpKey(user, totpKey), normalize(user), cachedAuths::invalidate);
    }

    @Override
    public void invalidateCache(String playerName) {
        cachedAuths.invalidate(normalize(playerName));
    }

}
