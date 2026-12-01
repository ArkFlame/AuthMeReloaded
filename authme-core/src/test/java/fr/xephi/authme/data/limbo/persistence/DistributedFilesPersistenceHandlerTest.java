package fr.xephi.authme.data.limbo.persistence;

import com.google.common.io.Files;
import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.limbo.LimboPlayer;
import fr.xephi.authme.data.limbo.UserGroup;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.LimboSettings;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static fr.xephi.authme.TestHelper.PROJECT_ROOT;
import static fr.xephi.authme.TestHelper.TEST_RESOURCES_FOLDER;
import static fr.xephi.authme.data.limbo.LimboPlayerMatchers.hasLocation;
import static fr.xephi.authme.data.limbo.LimboPlayerMatchers.isLimbo;
import static java.util.UUID.fromString;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.arrayContainingInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * Test for {@link DistributedFilesPersistenceHandler}.
 */
@ExtendWith(MockitoExtension.class)
class DistributedFilesPersistenceHandlerTest {

    /** Player is in seg32-10110 and should be migrated into seg16-f. */
    private static final UUID MIGRATED_UUID = fromString("f6a97c88-7c8f-c12e-4931-6206d4ca067d");
    private static final Matcher<LimboPlayer> MIGRATED_LIMBO_MATCHER =
        isLimbo(false, true, 0.2f, 0.1f, new UserGroup("noob"));

    /** Existing player in seg16-f. */
    private static final UUID UUID_FAB69 = fromString("fab69c88-2cd0-1fed-f00d-dead14ca067d");
    private static final Matcher<LimboPlayer> FAB69_MATCHER = isLimbo(false, false, 0.2f, 0.1f, new UserGroup(""));

    /** Player in seg16-8. */
    private static final UUID UUID_STAFF = fromString("88897c88-7c8f-c12e-4931-6206d4ca067d");
    private static final Matcher<LimboPlayer> STAFF_MATCHER =
        isLimbo(true, false, 0.3f, 0.1f, new UserGroup("staff"), new UserGroup("mod"));

    private static final UUID UUID_8C679 = fromString("8c679491-1234-abcd-9102-1fa6e0cc3f81");
    private static final Matcher<LimboPlayer> SC679_MATCHER =
        isLimbo(false, true, 0.1f, 0.0f, new UserGroup("primary"));

    /** UUID for which no data is stored (belongs to a segment file that does not exist, seg16-4). */
    private static final UUID UNKNOWN_UUID = fromString("42d1cc0b-8f12-d04a-e7ba-a067d05cdc39");

    /** UUID for which no data is stored (belongs to an existing segment file: seg16-8). */
    private static final UUID UNKNOWN_UUID2 = fromString("84d1cc0b-8f12-d04a-e7ba-a067d05cdc39");

    private static final String[] EXPECTED_SEGMENT_FILES = {"seg16-8-limbo.json", "seg16-f-limbo.json"};

    private DistributedFilesPersistenceHandler persistenceHandler;

    @Mock
    private Settings settings;
    @Mock
    private BukkitService bukkitService;
    @TempDir
    File dataFolder;
    private File playerDataFolder;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void setUpClasses() throws IOException {
        given(settings.getProperty(LimboSettings.DISTRIBUTION_SIZE)).willReturn(SegmentSize.SIXTEEN);
        playerDataFolder = new File(dataFolder, "playerdata");
        playerDataFolder.mkdir();

        for (File file : new File(TEST_RESOURCES_FOLDER + PROJECT_ROOT + "data/limbo").listFiles()) {
            Files.copy(file, new File(playerDataFolder, file.getName()));
        }

        given(bukkitService.getWorld(anyString()))
            .willAnswer(invocation -> {
                World world = mock(World.class);
                lenient().when(world.getName()).thenReturn(invocation.getArgument(0));
                return world;
            });

        persistenceHandler = new DistributedFilesPersistenceHandler(dataFolder, bukkitService, settings);
    }

    // Note ljacqu 20170314: These tests are slow to set up, so some test several things at once

    @Test
    void shouldMigrateOldSegmentFilesOnStartup() {
        // Ensure that only the files of the current segmenting scheme remain
        assertThat(playerDataFolder.list(), arrayContainingInAnyOrder(EXPECTED_SEGMENT_FILES));

        // Check that the expected limbo players can be read
        assertExistingLimboPlayers();

        // Check that unknown players are null (whose segment file exists and does not exist)
        assertThat(persistenceHandler.getLimboPlayer(mockPlayerWithUuid(UNKNOWN_UUID)), nullValue());
        assertThat(persistenceHandler.getLimboPlayer(mockPlayerWithUuid(UNKNOWN_UUID2)), nullValue());
    }

    @Test
    void shouldRemovePlayer() {
        Player playerToRemove = mockPlayerWithUuid(UUID_STAFF);
        Player unknownPlayerToRemove = mockPlayerWithUuid(UNKNOWN_UUID);

        persistenceHandler.removeLimboPlayer(playerToRemove);
        persistenceHandler.removeLimboPlayer(unknownPlayerToRemove);

        assertThat(persistenceHandler.getLimboPlayer(playerToRemove), nullValue());
        assertThat(persistenceHandler.getLimboPlayer(unknownPlayerToRemove), nullValue());
        // Player in same segment should still exist...
        assertThat(persistenceHandler.getLimboPlayer(mockPlayerWithUuid(UUID_8C679)), SC679_MATCHER);

        // Check that we didn't create seg16-4 by deleting UNKNOWN_UUID.
        assertThat(playerDataFolder.list(), arrayContainingInAnyOrder(EXPECTED_SEGMENT_FILES));
    }

    @Test
    void shouldAddPlayer() {
        Player uuidToAdd1 = mockPlayerWithUuid(UNKNOWN_UUID);
        Location location1 = mockLocation("1world");
        LimboPlayer limbo1 = new LimboPlayer(location1, false, Collections.singletonList(new UserGroup("group-1")), true, 0.1f, 0.2f);
        Player uuidToAdd2 = mockPlayerWithUuid(UNKNOWN_UUID2);
        Location location2 = mockLocation("2world");
        LimboPlayer limbo2 = new LimboPlayer(location2, true, Collections.emptyList(), false, 0.0f, 0.25f);

        persistenceHandler.saveLimboPlayer(uuidToAdd1, limbo1);
        persistenceHandler.saveLimboPlayer(uuidToAdd2, limbo2);

        assertThat(persistenceHandler.getLimboPlayer(uuidToAdd1), allOf(isLimbo(limbo1), hasLocation(location1)));
        assertThat(persistenceHandler.getLimboPlayer(uuidToAdd2), allOf(isLimbo(limbo2), hasLocation(location2)));

        assertExistingLimboPlayers();
    }

    @Test
    void shouldHandleReadErrorGracefully() throws IOException {
        File invalidFile = new File(playerDataFolder, "seg16-4-limbo.json");
        assertThat(invalidFile.exists(), equalTo(false));
        Files.write("not valid json".getBytes(), invalidFile);

        LimboPlayer result = persistenceHandler.getLimboPlayer(mockPlayerWithUuid(UNKNOWN_UUID));

        assertThat(result, nullValue());
    }

    @Test
    void shouldNotSerializeAccessToDifferentSegments() throws InterruptedException {
        @SuppressWarnings("unchecked")
        ConcurrentHashMap<String, Object> locks = ReflectionTestUtils.getFieldValue(
            DistributedFilesPersistenceHandler.class, persistenceHandler, "segmentLocks");
        Object lockedSegment = locks.computeIfAbsent("seg16-8", key -> new Object());
        Object otherSegment = locks.computeIfAbsent("seg16-f", key -> new Object());
        assertThat(lockedSegment, not(sameInstance(otherSegment)));

        CountDownLatch segmentHeld = new CountDownLatch(1);
        CountDownLatch releaseSegment = new CountDownLatch(1);
        // Holding the handler monitor as well would block the old single-monitor implementation.
        Thread holder = new Thread(() -> {
            synchronized (persistenceHandler) {
                synchronized (lockedSegment) {
                    segmentHeld.countDown();
                    await(releaseSegment);
                }
            }
        });
        holder.start();
        assertThat(segmentHeld.await(3, TimeUnit.SECONDS), is(true));

        Player otherPlayer = mockPlayerWithUuid(UUID_FAB69);
        CountDownLatch otherDone = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            persistenceHandler.getLimboPlayer(otherPlayer);
            otherDone.countDown();
        });
        worker.start();
        try {
            assertThat(otherDone.await(3, TimeUnit.SECONDS), is(true));
        } finally {
            releaseSegment.countDown();
            holder.join(3000);
            worker.join(3000);
        }
        assertThat(holder.isAlive(), is(false));
        assertThat(worker.isAlive(), is(false));
    }

    @Test
    void shouldKeepBothPlayersWhenSavingSameSegmentConcurrently() throws InterruptedException {
        Player staff = mockPlayerWithUuid(UUID_STAFF);
        Player other = mockPlayerWithUuid(UUID_8C679);
        LimboPlayer staffLimbo = new LimboPlayer(mockLocation("world1"), false,
            Collections.singletonList(new UserGroup("staff-concurrent")), true, 0.11f, 0.22f);
        LimboPlayer otherLimbo = new LimboPlayer(mockLocation("world2"), true,
            Collections.singletonList(new UserGroup("other-concurrent")), false, 0.33f, 0.44f);

        CountDownLatch start = new CountDownLatch(1);
        Thread first = new Thread(() -> { await(start); persistenceHandler.saveLimboPlayer(staff, staffLimbo); });
        Thread second = new Thread(() -> { await(start); persistenceHandler.saveLimboPlayer(other, otherLimbo); });
        first.start();
        second.start();
        start.countDown();
        first.join(3000);
        second.join(3000);

        assertThat(first.isAlive(), is(false));
        assertThat(second.isAlive(), is(false));
        assertThat(persistenceHandler.getLimboPlayer(staff), isLimbo(staffLimbo));
        assertThat(persistenceHandler.getLimboPlayer(other), isLimbo(otherLimbo));
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                Thread.currentThread().interrupt();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void assertExistingLimboPlayers() {
        assertThat(persistenceHandler.getLimboPlayer(mockPlayerWithUuid(MIGRATED_UUID)), MIGRATED_LIMBO_MATCHER);
        assertThat(persistenceHandler.getLimboPlayer(mockPlayerWithUuid(UUID_FAB69)), FAB69_MATCHER);
        assertThat(persistenceHandler.getLimboPlayer(mockPlayerWithUuid(UUID_STAFF)), STAFF_MATCHER);
        assertThat(persistenceHandler.getLimboPlayer(mockPlayerWithUuid(UUID_8C679)), SC679_MATCHER);
    }

    private static Player mockPlayerWithUuid(UUID uuid) {
        Player player = mock(Player.class);
        given(player.getUniqueId()).willReturn(uuid);
        return player;
    }

    private static Location mockLocation(String worldName) {
        World world = mock(World.class);
        given(world.getName()).willReturn(worldName);
        Location location = mock(Location.class);
        given(location.getWorld()).willReturn(world);
        return location;
    }
}
