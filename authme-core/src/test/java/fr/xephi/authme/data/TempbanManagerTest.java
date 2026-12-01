package fr.xephi.authme.data;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.expiring.TimedCounter;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToRunOnGlobalRegion;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.lessThan;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link TempbanManager}.
 */
@ExtendWith(MockitoExtension.class)
class TempbanManagerTest {

    private static final long DATE_TOLERANCE_MILLISECONDS = 60_000L;
    private static final long TEST_EXPIRATION_THRESHOLD = 120_000L;

    @Mock
    private BukkitService bukkitService;

    @Mock
    private Messages messages;

    @Test
    void shouldAddCounts() {
        // given
        TempbanManager manager = newManager(3, 60, "");
        String address = "192.168.1.1";

        // when
        manager.increaseCount(address, "Bob");
        manager.increaseCount(address, "Todd");

        // then
        assertThat(manager.shouldTempban(address), equalTo(false));
        assertHasCount(manager, address, "bob", 1);
        assertHasCount(manager, address, "todd", 1);
        manager.increaseCount(address, "Bob");
        assertThat(manager.shouldTempban(address), equalTo(true));
        assertThat(manager.shouldTempban("10.0.0.1"), equalTo(false));
    }

    @Test
    void shouldIncreaseAndResetCount() {
        // given
        String address = "192.168.1.2";
        TempbanManager manager = newManager(3, 60, "");

        // when
        manager.increaseCount(address, "test");
        manager.increaseCount(address, "test");
        manager.increaseCount(address, "test");

        // then
        assertThat(manager.shouldTempban(address), equalTo(true));
        assertHasCount(manager, address, "test", 3);

        // when 2
        manager.resetCount(address, "test");

        // then 2
        assertThat(manager.shouldTempban(address), equalTo(false));
        assertHasNoEntries(manager, address);
    }

    @Test
    void shouldResetCountRegardlessOfNameCase() {
        // given
        String address = "192.168.1.4";
        TempbanManager manager = newManager(3, 60, "");
        manager.increaseCount(address, "bobby");
        manager.increaseCount(address, "bobby");

        // when
        manager.resetCount(address, "Bobby");

        // then
        assertHasNoEntries(manager, address);
    }

    @Test
    void shouldNotIncreaseCountForDisabledTempban() {
        // given
        String address = "192.168.1.3";
        Settings settings = mockSettings(1, 5, "");
        given(settings.getProperty(SecuritySettings.TEMPBAN_ON_MAX_LOGINS)).willReturn(false);
        TempbanManager manager = new TempbanManager(bukkitService, messages, settings);

        // when
        manager.increaseCount(address, "username");

        // then
        assertThat(manager.shouldTempban(address), equalTo(false));
        assertHasNoEntries(manager, address);
    }

    @Test
    void shouldNotCheckCountIfTempbanIsDisabled() {
        // given
        String address = "192.168.1.4";
        Settings settings = mockSettings(1, 5, "");
        TempbanManager manager = new TempbanManager(bukkitService, messages, settings);
        given(settings.getProperty(SecuritySettings.TEMPBAN_ON_MAX_LOGINS)).willReturn(false);

        // when
        manager.increaseCount(address, "username");
        // assumptions
        assertThat(manager.shouldTempban(address), equalTo(true));
        assertHasCount(manager, address, "username", 1);
        // end assumptions
        manager.reload(settings);
        boolean result = manager.shouldTempban(address);

        // then
        assertThat(result, equalTo(false));
    }

    @Test
    void shouldNotIssueBanIfDisabled() {
        // given
        Settings settings = mockSettings(0, 0, "");
        given(settings.getProperty(SecuritySettings.TEMPBAN_ON_MAX_LOGINS)).willReturn(false);
        Player player = mock(Player.class);
        TempbanManager manager = new TempbanManager(bukkitService, messages, settings);

        // when
        manager.tempbanPlayer(player);

        // then
        verifyNoInteractions(player, bukkitService);
    }

    @ParameterizedTest
    @MethodSource("banPlayerCases")
    void shouldBanPlayerIp(String ip, String customCommand, boolean performsIpBan) {
        // given
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Bob");
        TestHelper.mockIpAddressToPlayer(player, ip);
        String banReason = "IP ban too many logins";
        given(messages.retrieveSingle(player, MessageKey.TEMPBAN_MAX_LOGINS)).willReturn(banReason);
        TempbanManager manager = newManager(2, 100, customCommand);
        setBukkitServiceToRunOnGlobalRegion(bukkitService);
        if (performsIpBan) {
            setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);
        }

        // when
        manager.tempbanPlayer(player);

        // then
        if (performsIpBan) {
            verify(player).kickPlayer(banReason);
            ArgumentCaptor<Date> captor = ArgumentCaptor.forClass(Date.class);
            verify(bukkitService).banIp(eq(ip), eq(banReason), captor.capture(), eq("AuthMe"));

            // Compute the expected expiration date and check that the actual date is within the difference tolerance
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.MINUTE, 100);
            long expectedExpiration = cal.getTime().getTime();
            assertThat(Math.abs(captor.getValue().getTime() - expectedExpiration),
                lessThan(DATE_TOLERANCE_MILLISECONDS));
        } else {
            verify(bukkitService).dispatchConsoleCommand(customCommand.replace("%ip%", ip));
        }
    }

    private static Stream<Arguments> banPlayerCases() {
        return Stream.of(
            Arguments.of("123.45.67.89", "", true),
            Arguments.of("143.45.77.89", "banip %ip% 15d IP ban too many logins", false));
    }

    @Test
    void shouldResetCountAfterBan() {
        // given
        Player player = mock(Player.class);
        String ip = "22.44.66.88";
        TestHelper.mockIpAddressToPlayer(player, ip);
        String banReason = "kick msg";
        given(messages.retrieveSingle(player, MessageKey.TEMPBAN_MAX_LOGINS)).willReturn(banReason);
        TempbanManager manager = newManager(10, 60, "");
        manager.increaseCount(ip, "user");
        manager.increaseCount(ip, "name2");
        manager.increaseCount(ip, "user");
        setBukkitServiceToRunOnGlobalRegion(bukkitService);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        // when
        manager.tempbanPlayer(player);

        // then
        verify(player).kickPlayer(banReason);
        assertHasNoEntries(manager, ip);
    }

    @Test
    void shouldNotLoseOrDoubleCountFailuresDuringConcurrentCleanup() throws Exception {
        // given
        String address = "10.20.30.40";
        TempbanManager manager = newManager(1000, 60, "");
        int threadCount = 4;
        int incrementsPerThread = 50;
        // Four increment workers, one cleanup worker and the test thread itself.
        int workerCount = threadCount + 1;
        CyclicBarrier ready = new CyclicBarrier(workerCount + 1);
        ExecutorService executor = Executors.newFixedThreadPool(workerCount);
        List<Future<?>> workers = new ArrayList<>(workerCount);
        try {
            for (int i = 0; i < threadCount; ++i) {
                workers.add(executor.submit(() -> {
                    ready.await();
                    for (int n = 0; n < incrementsPerThread; ++n) {
                        manager.increaseCount(address, "Bobby");
                    }
                    return null;
                }));
            }
            workers.add(executor.submit(() -> {
                ready.await();
                for (int n = 0; n < incrementsPerThread; ++n) {
                    manager.performCleanup();
                }
                return null;
            }));
            // when
            ready.await();
            for (Future<?> worker : workers) {
                worker.get(10, TimeUnit.SECONDS);
            }
            // then
            assertHasCount(manager, address, "bobby", threadCount * incrementsPerThread);
        } finally {
            executor.shutdownNow();
        }
    }
    @Test
    void shouldResetCountEvenIfTempbanIsDisabled() {
        // given
        String address = "55.66.77.88";
        Settings settings = mockSettings(1, 60, "");
        TempbanManager manager = new TempbanManager(bukkitService, messages, settings);
        manager.increaseCount(address, "bobby");
        given(settings.getProperty(SecuritySettings.TEMPBAN_ON_MAX_LOGINS)).willReturn(false);
        manager.reload(settings);
        // when
        manager.resetCount(address, "BOBBY");
        given(settings.getProperty(SecuritySettings.TEMPBAN_ON_MAX_LOGINS)).willReturn(true);
        manager.reload(settings);
        // then
        assertThat(manager.shouldTempban(address), equalTo(false));
        assertHasNoEntries(manager, address);
    }
    @Test
    void shouldPerformCleanup() {
        // given
        Map<String, TimedCounter<String>> counts = new HashMap<>();
        counts.put("11.11.11.11", new TimedCounter<>(10, TimeUnit.MINUTES));
        TimedCounter<String> nonEmptyCounter = new TimedCounter<>(10, TimeUnit.MINUTES);
        nonEmptyCounter.increment("user");
        counts.put("33.33.33.33", nonEmptyCounter);

        TempbanManager manager = newManager(3, 10, "");
        ReflectionTestUtils.setField(TempbanManager.class, manager, "ipLoginFailureCounts", counts);

        // when
        manager.performCleanup();

        // then
        assertThat(counts.keySet(), contains("33.33.33.33"));
    }

    @Test
    void shouldApplyNewResetThresholdToExistingCounters() {
        // given
        String address = "192.168.50.1";
        TempbanManager manager = newManager(3, 60, "");
        manager.increaseCount(address, "bob");
        Settings reloaded = mock(Settings.class);
        given(reloaded.getProperty(SecuritySettings.TEMPBAN_ON_MAX_LOGINS)).willReturn(true);
        given(reloaded.getProperty(SecuritySettings.MAX_LOGIN_TEMPBAN)).willReturn(3);
        given(reloaded.getProperty(SecuritySettings.TEMPBAN_LENGTH)).willReturn(60);
        given(reloaded.getProperty(SecuritySettings.TEMPBAN_MINUTES_BEFORE_RESET)).willReturn(5);
        given(reloaded.getProperty(SecuritySettings.TEMPBAN_CUSTOM_COMMAND)).willReturn("");

        // when
        manager.reload(reloaded);

        // then
        TimedCounter<String> counter = getCounter(manager, address);
        long expiration = ReflectionTestUtils.getFieldValue(TimedCounter.class, counter, "expirationMillis");
        assertThat(expiration, equalTo(TimeUnit.MINUTES.toMillis(5)));
    }

    @Test
    void shouldKeepCrossThreadStateVolatile() throws NoSuchFieldException {
        // config state is written by reload() on the main thread and read on async login threads
        ConcurrentTestSupport.assertFieldsAreVolatile(TempbanManager.class,
            "isEnabled", "threshold", "length", "resetThreshold", "customCommand");
    }

    private TempbanManager newManager(int maxTries, int tempbanLength, String customCommand) {
        return new TempbanManager(bukkitService, messages, mockSettings(maxTries, tempbanLength, customCommand));
    }

    private static Settings mockSettings(int maxTries, int tempbanLength, String customCommand) {
        Settings settings = mock(Settings.class);
        given(settings.getProperty(SecuritySettings.TEMPBAN_ON_MAX_LOGINS)).willReturn(true);
        given(settings.getProperty(SecuritySettings.MAX_LOGIN_TEMPBAN)).willReturn(maxTries);
        given(settings.getProperty(SecuritySettings.TEMPBAN_LENGTH)).willReturn(tempbanLength);
        given(settings.getProperty(SecuritySettings.TEMPBAN_MINUTES_BEFORE_RESET))
            .willReturn((int) TEST_EXPIRATION_THRESHOLD / 60_000);
        given(settings.getProperty(SecuritySettings.TEMPBAN_CUSTOM_COMMAND)).willReturn(customCommand);
        return settings;
    }

    private static TimedCounter<String> getCounter(TempbanManager manager, String address) {
        Map<String, TimedCounter<String>> playerCounts = ReflectionTestUtils
            .getFieldValue(TempbanManager.class, manager, "ipLoginFailureCounts");
        return playerCounts.get(address);
    }

    private static void assertHasNoEntries(TempbanManager manager, String address) {
        TimedCounter<String> counter = getCounter(manager, address);
        assertThat(counter == null || counter.isEmpty(), equalTo(true));
    }

    private static void assertHasCount(TempbanManager manager, String address, String name, int count) {
        assertThat(getCounter(manager, address).get(name), equalTo(count));
    }
}
