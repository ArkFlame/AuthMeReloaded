package fr.xephi.authme.task.purge;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.initialization.StartupTestExtension;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PurgeSettings;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.google.common.collect.Sets.newHashSet;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToRunTaskAsynchronously;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.hamcrest.MockitoHamcrest.argThat;

/**
 * Test for {@link PurgeService}.
 */
@ExtendWith({MockitoExtension.class, StartupTestExtension.class})
class PurgeServiceTest {

    @InjectMocks
    private PurgeService purgeService;

    @Mock
    private BukkitService bukkitService;
    @Mock
    private DataSource dataSource;
    @Mock
    private Settings settings;
    @Mock
    private PermissionsManager permissionsManager;
    @Mock
    private PurgeExecutor executor;

    @ParameterizedTest
    @CsvSource({"false, 60", "true, 0"})
    void shouldNotRunAutoPurge(boolean useAutoPurge, int daysBeforeRemovePlayer) {
        given(settings.getProperty(PurgeSettings.USE_AUTO_PURGE)).willReturn(useAutoPurge);
        given(settings.getProperty(PurgeSettings.DAYS_BEFORE_REMOVE_PLAYER)).willReturn(daysBeforeRemovePlayer);

        purgeService.runAutoPurge();

        verifyNoInteractions(bukkitService, dataSource);
    }

    @Test
    void shouldRunAutoPurge() {
        given(settings.getProperty(PurgeSettings.USE_AUTO_PURGE)).willReturn(true);
        given(settings.getProperty(PurgeSettings.DAYS_BEFORE_REMOVE_PLAYER)).willReturn(60);
        Set<String> playerNames = newHashSet("alpha", "bravo", "charlie", "delta");
        given(dataSource.getRecordsToPurge(anyLong())).willReturn(playerNames);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        purgeService.runAutoPurge();

        ArgumentCaptor<Long> captor = ArgumentCaptor.forClass(Long.class);
        verify(dataSource).getRecordsToPurge(captor.capture());
        assertCorrectPurgeTimestamp(captor.getValue(), 60);
        assertThat(Boolean.TRUE, equalTo(
            ReflectionTestUtils.getFieldValue(PurgeService.class, purgeService, "isPurging")));
        verifyScheduledPurgeTask(null, playerNames);
    }

    @Test
    void shouldRecognizeNoPlayersToPurge() {
        final long delay = 123012301L;
        given(dataSource.getRecordsToPurge(delay)).willReturn(Collections.emptySet());
        CommandSender sender = mock(CommandSender.class);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        purgeService.runPurge(sender, delay);

        verify(dataSource).getRecordsToPurge(delay);
        verify(dataSource, never()).purgeRecords(anyCollection());
        verify(sender).sendMessage("No players to purge");
        verifyNoInteractions(permissionsManager);
        assertThat(Boolean.FALSE, equalTo(
            ReflectionTestUtils.getFieldValue(PurgeService.class, purgeService, "isPurging")));
    }

    @Test
    void shouldRunPurge() {
        final long delay = 1809714L;
        Set<String> playerNames = newHashSet("charlie", "delta", "echo", "foxtrot");
        given(dataSource.getRecordsToPurge(delay)).willReturn(playerNames);
        Player sender = mock(Player.class);
        UUID uuid = UUID.randomUUID();
        given(sender.getUniqueId()).willReturn(uuid);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        purgeService.runPurge(sender, delay);

        verify(dataSource).getRecordsToPurge(delay);
        verifyScheduledPurgeTask(uuid, playerNames);
    }

    @Test
    void shouldNotRunPurgeIfProcessIsAlreadyRunning() {
        purgeService.setPurging(true);
        CommandSender sender = mock(CommandSender.class);
        OfflinePlayer[] offlinePlayers = new OfflinePlayer[]{mock(OfflinePlayer.class), mock(OfflinePlayer.class)};

        purgeService.purgePlayers(sender, newHashSet("test", "names"), offlinePlayers);

        verify(sender).sendMessage(argThat(containsString("Purge is already in progress")));
        verifyNoInteractions(bukkitService, dataSource, permissionsManager);
    }

    @Test
    void shouldRejectConcurrentPurgeRequests() {
        List<Runnable> scheduled = new ArrayList<>();
        doAnswer(invocation -> {
            scheduled.add(invocation.getArgument(0));
            return null;
        }).when(bukkitService).runTaskAsynchronously(any(Runnable.class));
        given(dataSource.getRecordsToPurge(anyLong())).willReturn(Collections.emptySet());
        CommandSender first = mock(CommandSender.class);
        CommandSender second = mock(CommandSender.class);

        purgeService.runPurge(first, 123L);
        purgeService.runPurge(second, 123L);

        verify(bukkitService, times(1)).runTaskAsynchronously(any(Runnable.class));
        verify(second).sendMessage(argThat(containsString("Purge is already in progress")));
        verify(dataSource, never()).getRecordsToPurge(anyLong());
        assertThat(scheduled.size(), equalTo(1));

        scheduled.get(0).run();
        verify(dataSource).getRecordsToPurge(123L);
        assertThat(Boolean.FALSE, equalTo(
            ReflectionTestUtils.getFieldValue(PurgeService.class, purgeService, "isPurging")));
    }

    @Test
    void shouldReleasePurgeGuardWhenLookupFails() {
        CommandSender sender = mock(CommandSender.class);
        given(dataSource.getRecordsToPurge(anyLong())).willThrow(new IllegalStateException("db down"));
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        purgeService.runPurge(sender, 123L);

        verify(sender).sendMessage(argThat(containsString("Purge could not be started")));
        assertThat(Boolean.FALSE, equalTo(
            ReflectionTestUtils.getFieldValue(PurgeService.class, purgeService, "isPurging")));
    }

    @Test
    void shouldReleasePurgeGuardWhenSchedulingTaskFails() {
        CommandSender sender = mock(CommandSender.class);
        doThrow(new IllegalStateException("rejected"))
            .when(bukkitService).runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong());

        purgeService.purgePlayers(sender, newHashSet("test"), new OfflinePlayer[0]);

        verify(sender).sendMessage(argThat(containsString("Purge could not be started")));
        assertThat(Boolean.FALSE, equalTo(
            ReflectionTestUtils.getFieldValue(PurgeService.class, purgeService, "isPurging")));

        // A later purge must be accepted rather than rejected as "already in progress".
        CommandSender second = mock(CommandSender.class);
        doReturn(mock(fr.xephi.authme.service.CancellableTask.class))
            .when(bukkitService).runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong());
        purgeService.purgePlayers(second, newHashSet("next"), new OfflinePlayer[0]);

        verify(second, never()).sendMessage(argThat(containsString("already in progress")));
        assertThat(Boolean.TRUE, equalTo(
            ReflectionTestUtils.getFieldValue(PurgeService.class, purgeService, "isPurging")));
    }

    @Test
    void shouldExecutePurgeActions() {
        List<String> names = Arrays.asList("alpha", "bravo", "foxtrot");
        List<OfflinePlayer> offlinePlayers = Arrays.asList(
            mock(OfflinePlayer.class), mock(OfflinePlayer.class), mock(OfflinePlayer.class));

        purgeService.executePurge(offlinePlayers, names);

        verify(executor).executePurge(offlinePlayers, names);
    }

    private void assertCorrectPurgeTimestamp(long timestamp, int configuredDays) {
        final long toleranceMillis = 60_000L;
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DATE, -configuredDays);
        long expectedTimestamp = cal.getTimeInMillis();

        assertThat("Timestamp is equal to now minus " + configuredDays + " days (within tolerance)",
            Math.abs(timestamp - expectedTimestamp), not(greaterThan(toleranceMillis)));
    }

    private void verifyScheduledPurgeTask(UUID senderUuid, Set<String> names) {
        ArgumentCaptor<PurgeTask> captor = ArgumentCaptor.forClass(PurgeTask.class);
        verify(bukkitService).runTaskTimerAsynchronously(captor.capture(), eq(0L), eq(1L));
        PurgeTask task = captor.getValue();

        Object senderInTask = ReflectionTestUtils.getFieldValue(PurgeTask.class, task, "sender");
        Set<String> namesInTask = ReflectionTestUtils.getFieldValue(PurgeTask.class, task, "toPurge");
        assertThat(senderInTask, equalTo(senderUuid));
        assertThat(namesInTask, containsInAnyOrder(names.toArray()));
    }
}
