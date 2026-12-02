package fr.xephi.authme.data.limbo.persistence;

import ch.jalu.injector.factory.Factory;
import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.data.limbo.LimboPlayer;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.LimboSettings;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static fr.xephi.authme.data.limbo.persistence.PersistenceTestFixtures.mockPlayer;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Focused tests for the bounded cache and write-behind behavior of {@link LimboPersistence}.
 */
@ExtendWith(MockitoExtension.class)
class LimboPersistenceWriteBehindTest {

    private LimboPersistence persistence;
    private LimboPersistenceHandler handler;

    @Mock
    private Factory<LimboPersistenceHandler> handlerFactory;

    @Mock
    private Settings settings;

    @Mock
    private BukkitService bukkitService;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        given(settings.getProperty(LimboSettings.LIMBO_PERSISTENCE_TYPE)).willReturn(LimboPersistenceType.DISABLED);
        given(handlerFactory.newInstance(any(Class.class)))
            .willAnswer(invocation -> mock((Class<?>) invocation.getArgument(0)));
        persistence = new LimboPersistence(settings, handlerFactory);
        handler = mock(LimboPersistenceHandler.class);
        ReflectionTestUtils.setField(LimboPersistence.class, persistence, "handler", handler);
    }

    @AfterEach
    void tearDown() {
        persistence.shutdown();
    }

    @Test
    void shouldLoadFromDiskOnceAndServeFromCache() {
        Player player = mockPlayer(UUID.randomUUID());
        LimboPlayer limbo = mock(LimboPlayer.class);
        given(handler.getLimboPlayer(player)).willReturn(limbo);

        persistence.preload(player);
        assertThat(persistence.getLimboPlayer(player), sameInstance(limbo));
        assertThat(persistence.getLimboPlayer(player), sameInstance(limbo));

        verify(handler, times(1)).getLimboPlayer(player);
    }

    @Test
    void shouldLoadOnExecutorThreadAndServeTheCachedSnapshot() {
        Player player = mockPlayer(UUID.randomUUID());
        LimboPlayer limbo = mock(LimboPlayer.class);
        AtomicReference<String> readerThread = new AtomicReference<>();
        doAnswer(invocation -> {
            readerThread.set(Thread.currentThread().getName());
            return limbo;
        }).when(handler).getLimboPlayer(player);

        assertThat(persistence.getLimboPlayer(player), sameInstance(limbo));
        assertThat(persistence.getLimboPlayer(player), sameInstance(limbo));

        assertThat(readerThread.get(), equalTo("AuthMe-limbo-write-behind"));
        assertThat(readerThread.get(), not(equalTo(Thread.currentThread().getName())));
        verify(handler, times(1)).getLimboPlayer(player);
    }

    @Test
    void shouldWriteOnBackgroundThreadAndFlushPendingWriteOnCallerThread() throws InterruptedException {
        Player queuedPlayer = mockPlayer(UUID.randomUUID());
        Player flushedPlayer = mockPlayer(UUID.randomUUID());
        CountDownLatch writerBusy = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        CountDownLatch flushWriteSeen = new CountDownLatch(1);
        Map<Player, String> writerThreads = new ConcurrentHashMap<>();
        AtomicInteger calls = new AtomicInteger();
        doAnswer(invocation -> {
            Player saved = invocation.getArgument(0);
            writerThreads.put(saved, Thread.currentThread().getName());
            if (calls.incrementAndGet() == 1) {
                writerBusy.countDown();
                releaseWriter.await(3, TimeUnit.SECONDS);
            } else {
                flushWriteSeen.countDown();
            }
            return null;
        }).when(handler).saveLimboPlayer(any(Player.class), any(LimboPlayer.class));

        persistence.saveLimboPlayer(queuedPlayer, mock(LimboPlayer.class));
        assertThat(writerBusy.await(3, TimeUnit.SECONDS), is(true));
        persistence.saveLimboPlayer(flushedPlayer, mock(LimboPlayer.class));

        // Free the writer as soon as flush writes the still-queued snapshot on this thread.
        Thread releaser = new Thread(() -> {
            try {
                flushWriteSeen.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            releaseWriter.countDown();
        }, "test-releaser");
        releaser.setDaemon(true);
        releaser.start();

        persistence.flush();
        releaser.join(3000);

        assertThat(flushWriteSeen.await(1, TimeUnit.SECONDS), is(true));
        assertThat(writerThreads.get(queuedPlayer), equalTo("AuthMe-limbo-write-behind"));
        assertThat(writerThreads.get(flushedPlayer), equalTo(Thread.currentThread().getName()));
    }

    @Test
    void shouldFlushPendingWritesOnShutdownAndKeepWritingSynchronouslyAfterwards() {
        Player player = mockPlayer(UUID.randomUUID());
        LimboPlayer limbo = mock(LimboPlayer.class);

        persistence.saveLimboPlayer(player, limbo);
        persistence.shutdown();

        verify(handler, times(1)).saveLimboPlayer(player, limbo);

        Player latePlayer = mockPlayer(UUID.randomUUID());
        LimboPlayer lateLimbo = mock(LimboPlayer.class);
        persistence.saveLimboPlayer(latePlayer, lateLimbo);
        verify(handler, times(1)).saveLimboPlayer(latePlayer, lateLimbo);
    }

    @Test
    void shouldPersistLatestSaveAfterReloadDropsTheQueuedSnapshot() throws InterruptedException {
        Player blocker = mockPlayer(UUID.randomUUID());
        Player player = mockPlayer(UUID.randomUUID());
        LimboPlayer first = mock(LimboPlayer.class);
        LimboPlayer latest = mock(LimboPlayer.class);
        CountDownLatch writerBusy = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        CountDownLatch flushWriteSeen = new CountDownLatch(1);
        doAnswer(invocation -> {
            writerBusy.countDown();
            if (!releaseWriter.await(3, TimeUnit.SECONDS)) {
                Thread.currentThread().interrupt();
            }
            return null;
        }).when(handler).getLimboPlayer(blocker);
        doAnswer(invocation -> {
            flushWriteSeen.countDown();
            return null;
        }).when(handler).saveLimboPlayer(any(Player.class), any(LimboPlayer.class));

        LimboPersistenceHandler reloadedHandler = mock(LimboPersistenceHandler.class);
        given(settings.getProperty(LimboSettings.LIMBO_PERSISTENCE_TYPE))
            .willReturn(LimboPersistenceType.INDIVIDUAL_FILES);
        given(handlerFactory.newInstance(LimboPersistenceType.INDIVIDUAL_FILES.getImplementationClass()))
            .willAnswer(invocation -> reloadedHandler);

        // Keep the single writer busy so the write queued below is still pending when reload runs.
        Thread blockingLoad = new Thread(() -> persistence.preload(blocker), "test-blocking-load");
        blockingLoad.setDaemon(true);
        blockingLoad.start();
        assertThat(writerBusy.await(3, TimeUnit.SECONDS), is(true));

        persistence.saveLimboPlayer(player, first);
        Thread reloadedThread = Thread.currentThread();
        Thread reloadInterrupter = new Thread(() -> {
            try {
                if (flushWriteSeen.await(3, TimeUnit.SECONDS)) {
                    reloadedThread.interrupt();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "test-reload-interrupter");
        reloadInterrupter.setDaemon(true);
        reloadInterrupter.start();

        // The interrupted barrier wait lets reload finish while the old write task is still queued.
        persistence.reload(settings);
        try {
            reloadInterrupter.join(3000);
        } catch (InterruptedException e) {
            // the interrupt may land after reload returned; it is cleared below either way
            reloadInterrupter.join(3000);
        }
        Thread.interrupted();

        Set<Player> writeScheduled = ReflectionTestUtils.getFieldValue(
            LimboPersistence.class, persistence, "writeScheduled");
        assertThat(writeScheduled.contains(player), is(false));

        persistence.saveLimboPlayer(player, latest);
        releaseWriter.countDown();
        blockingLoad.join(3000);
        persistence.flush();

        verify(reloadedHandler, times(1)).saveLimboPlayer(player, latest);
        verify(reloadedHandler, never()).saveLimboPlayer(player, first);
    }

    @Test
    void shouldExecuteQueuedDeletionBeforeShutdownReturns() {
        Player player = mockPlayer(UUID.randomUUID());
        CountDownLatch deletionSeen = new CountDownLatch(1);
        doAnswer(invocation -> {
            deletionSeen.countDown();
            return null;
        }).when(handler).removeLimboPlayer(player);

        persistence.removeLimboPlayer(player);
        persistence.shutdown();

        // shutdown waits for the writer, so the queued deletion has run by the time it returns.
        assertThat(deletionSeen.getCount(), is(0L));
        verify(handler, times(1)).removeLimboPlayer(player);
    }

    @Test
    void shouldRetainRejectedWritesForFlushInsteadOfRunningOnCaller() throws InterruptedException {
        Player blocker = mockPlayer(UUID.randomUUID());
        CountDownLatch writerBusy = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        doAnswer(invocation -> {
            writerBusy.countDown();
            releaseWriter.await(3, TimeUnit.SECONDS);
            return null;
        }).when(handler).getLimboPlayer(blocker);

        Thread loader = new Thread(() -> persistence.preload(blocker), "test-saturated-load");
        loader.setDaemon(true);
        loader.start();
        assertThat(writerBusy.await(3, TimeUnit.SECONDS), is(true));

        // Fill the 1024-slot queue and then overflow it while the writer is busy.
        Map<Player, LimboPlayer> saved = new LinkedHashMap<>();
        for (int i = 0; i < 1100; i++) {
            Player player = mockPlayer(UUID.randomUUID());
            LimboPlayer limbo = mock(LimboPlayer.class);
            saved.put(player, limbo);
            persistence.saveLimboPlayer(player, limbo);
        }

        // Rejected writes must never run on the calling thread while the queue is saturated.
        verify(handler, never()).saveLimboPlayer(any(Player.class), any(LimboPlayer.class));

        Map<Player, ?> pendingWrites = ReflectionTestUtils.getFieldValue(
            LimboPersistence.class, persistence, "pendingWrites");
        Set<Player> writeScheduled = ReflectionTestUtils.getFieldValue(
            LimboPersistence.class, persistence, "writeScheduled");
        Player rejected = pendingWrites.keySet().stream()
            .filter(player -> !writeScheduled.contains(player))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Expected a rejected write to be retained"));
        LimboPlayer rejectedLimbo = saved.get(rejected);

        releaseWriter.countDown();
        loader.join(3000);
        persistence.flush();

        verify(handler).saveLimboPlayer(rejected, rejectedLimbo);
    }

    @Test
    void shouldFallBackToEmptyLimboWhenLoadExceedsBoundedWait() throws InterruptedException {
        Player blocker = mockPlayer(UUID.randomUUID());
        CountDownLatch writerBusy = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        doAnswer(invocation -> {
            writerBusy.countDown();
            releaseWriter.await(5, TimeUnit.SECONDS);
            return null;
        }).when(handler).getLimboPlayer(blocker);

        Thread loader = new Thread(() -> persistence.preload(blocker), "test-timeout-load");
        loader.setDaemon(true);
        loader.start();
        assertThat(writerBusy.await(3, TimeUnit.SECONDS), is(true));

        Player player = mockPlayer(UUID.randomUUID());
        long start = System.nanoTime();
        LimboPlayer result = persistence.getLimboPlayer(player);
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        assertThat(result, nullValue());
        assertThat(elapsedMillis, lessThan(5000L));
        // The blocking load task was still holding the writer, so the wait was bounded, not the full timeout.
        assertThat(releaseWriter.getCount(), is(1L));

        releaseWriter.countDown();
        loader.join(3000);
    }

    @Test
    void shouldReturnNullForMalformedJsonWithoutThrowing(@TempDir File dataFolder) throws IOException {
        IndividualFilesPersistenceHandler realHandler = new IndividualFilesPersistenceHandler(dataFolder, bukkitService);
        ReflectionTestUtils.setField(LimboPersistence.class, persistence, "handler", realHandler);
        UUID uuid = UUID.randomUUID();
        File folder = new File(dataFolder, "playerdata" + File.separator + uuid);
        Files.createDirectories(folder.toPath());
        Files.write(new File(folder, "data.json").toPath(), "{ not json".getBytes(StandardCharsets.UTF_8));

        Player player = mockPlayer(uuid);
        persistence.preload(player);
        assertThat(persistence.getLimboPlayer(player), nullValue());
    }

    @Test
    void shouldDeleteOnlyTargetedDataAndNotFollowSymlinks(@TempDir File dataFolder) throws IOException {
        IndividualFilesPersistenceHandler realHandler = new IndividualFilesPersistenceHandler(dataFolder, bukkitService);
        ReflectionTestUtils.setField(LimboPersistence.class, persistence, "handler", realHandler);
        File playerData = new File(dataFolder, "playerdata");
        assertThat(playerData.isDirectory(), is(true));

        UUID uuid = UUID.randomUUID();
        File folder = new File(playerData, uuid.toString());
        Files.createDirectories(folder.toPath());
        File dataFile = new File(folder, "data.json");
        Files.write(dataFile.toPath(), "{}".getBytes(StandardCharsets.UTF_8));

        File outside = new File(dataFolder, "outside.txt");
        Files.write(outside.toPath(), "keep".getBytes(StandardCharsets.UTF_8));
        Files.createSymbolicLink(new File(folder, "escape.json").toPath(), outside.toPath());

        UUID otherUuid = UUID.randomUUID();
        File otherData = new File(new File(playerData, otherUuid.toString()), "data.json");
        Files.createDirectories(otherData.getParentFile().toPath());
        Files.write(otherData.toPath(), "{}".getBytes(StandardCharsets.UTF_8));

        persistence.removeLimboPlayer(mockPlayer(uuid));
        persistence.flush();

        assertThat(dataFile.exists(), is(false));
        assertThat(outside.exists(), is(true));
        assertThat(otherData.exists(), is(true));
        // A symlink is removed as a link, never traversed; the outside target survives.
        assertThat(new File(folder, "escape.json").exists(), is(true));

        // A symlinked player folder must be refused entirely.
        File outsideFolder = new File(dataFolder, "outside-folder");
        Files.createDirectories(outsideFolder.toPath());
        File protectedFile = new File(outsideFolder, "data.json");
        Files.write(protectedFile.toPath(), "{}".getBytes(StandardCharsets.UTF_8));
        UUID linkedUuid = UUID.randomUUID();
        Files.createSymbolicLink(new File(playerData, linkedUuid.toString()).toPath(), outsideFolder.toPath());

        persistence.removeLimboPlayer(mockPlayer(linkedUuid));
        persistence.flush();

        assertThat(protectedFile.exists(), is(true));
    }

    @Test
    void shouldRunWriteInlineInsteadOfLosingItWhenWriterIsAlreadyClosed() {
        ExecutorService closedWriter = Executors.newSingleThreadExecutor();
        closedWriter.shutdown();
        LimboPersistence closed = newPersistenceWithWriter(closedWriter);
        Player player = mockPlayer(UUID.randomUUID());
        LimboPlayer limbo = mock(LimboPlayer.class);

        closed.saveLimboPlayer(player, limbo);

        verify(handler).saveLimboPlayer(player, limbo);
        closed.shutdown();
    }

    @Test
    void shouldRunRemovalInlineWhenWriterIsAlreadyClosed() {
        ExecutorService closedWriter = Executors.newSingleThreadExecutor();
        closedWriter.shutdown();
        LimboPersistence closed = newPersistenceWithWriter(closedWriter);
        Player player = mockPlayer(UUID.randomUUID());

        closed.removeLimboPlayer(player);

        verify(handler).removeLimboPlayer(player);
        closed.shutdown();
    }

    @Test
    void shouldDrainPendingWritesOnShutdownExactlyOnceAndStayIdempotent() {
        LimboPersistence instance = newPersistenceWithWriter(Executors.newSingleThreadExecutor());
        Player queued = mockPlayer(UUID.randomUUID());
        LimboPlayer queuedLimbo = mock(LimboPlayer.class);
        instance.saveLimboPlayer(queued, queuedLimbo);

        instance.shutdown();
        instance.shutdown();

        verify(handler, times(1)).saveLimboPlayer(queued, queuedLimbo);
        Player late = mockPlayer(UUID.randomUUID());
        LimboPlayer lateLimbo = mock(LimboPlayer.class);
        instance.saveLimboPlayer(late, lateLimbo);
        verify(handler).saveLimboPlayer(late, lateLimbo);
    }

    private LimboPersistence newPersistenceWithWriter(ExecutorService writer) {
        LimboPersistence instance = new LimboPersistence(settings, handlerFactory, writer);
        ReflectionTestUtils.setField(LimboPersistence.class, instance, "handler", handler);
        return instance;
    }
}
