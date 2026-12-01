package fr.xephi.authme.initialization;

import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.EmailSettings;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link OnStartupTasks}.
 */
@ExtendWith({MockitoExtension.class, StartupTestExtension.class})
class OnStartupTasksTest {

    @InjectMocks
    private OnStartupTasks onStartupTasks;

    @Mock
    private DataSource dataSource;
    @Mock
    private Settings settings;
    @Mock
    private BukkitService bukkitService;
    @Mock
    private Messages messages;

    @Test
    void shouldNotScheduleRecallTaskWhenDisabled() {
        given(settings.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(false);

        assertThat(onStartupTasks.scheduleRecallEmailTask(), nullValue());
        verify(bukkitService, never()).runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong());
    }

    @Test
    void shouldRemindPlayersWithoutEmailOnGlobalRegion() {
        given(settings.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(true);
        given(settings.getProperty(EmailSettings.DELAY_RECALL)).willReturn(5);
        given(dataSource.getLoggedPlayersWithEmptyMail()).willReturn(Collections.singletonList("bobby"));
        onStartupTasks.scheduleRecallEmailTask();
        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(bukkitService).runTaskTimerAsynchronously(taskCaptor.capture(), anyLong(), anyLong());

        taskCaptor.getValue().run();

        verify(bukkitService).runOnGlobalRegion(any(Runnable.class));
    }

    @Test
    void shouldNotScheduleRecallTaskTwice() {
        CancellableTask task = mock(CancellableTask.class);
        given(settings.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(true);
        given(settings.getProperty(EmailSettings.DELAY_RECALL)).willReturn(5);
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong())).willReturn(task);

        assertSame(task, onStartupTasks.scheduleRecallEmailTask());
        assertSame(task, onStartupTasks.scheduleRecallEmailTask());

        verify(bukkitService, times(1)).runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong());
    }

    @Test
    void shouldCancelRecallTaskOnRepeatedCloseAndNotReschedule() {
        CancellableTask task = mock(CancellableTask.class);
        given(settings.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(true);
        given(settings.getProperty(EmailSettings.DELAY_RECALL)).willReturn(5);
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong())).willReturn(task);
        onStartupTasks.scheduleRecallEmailTask();

        onStartupTasks.close();
        onStartupTasks.close();

        verify(task).cancel();
        assertThat(onStartupTasks.scheduleRecallEmailTask(), nullValue());
        verify(bukkitService, times(1)).runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong());
    }

    @Test
    void shouldRescheduleRecallTaskWhenDelayChangesOnReload() {
        CancellableTask first = mock(CancellableTask.class);
        CancellableTask second = mock(CancellableTask.class);
        given(settings.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(true);
        given(settings.getProperty(EmailSettings.DELAY_RECALL)).willReturn(5);
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong()))
            .willReturn(first, second);
        onStartupTasks.scheduleRecallEmailTask();

        given(settings.getProperty(EmailSettings.DELAY_RECALL)).willReturn(10);
        onStartupTasks.reload(settings);

        verify(first).cancel();
        verify(bukkitService, times(2)).runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong());
    }

    @Test
    void shouldCancelRecallTaskWhenDisabledOnReload() {
        CancellableTask task = mock(CancellableTask.class);
        given(settings.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(true);
        given(settings.getProperty(EmailSettings.DELAY_RECALL)).willReturn(5);
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong())).willReturn(task);
        onStartupTasks.scheduleRecallEmailTask();

        given(settings.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(false);
        onStartupTasks.reload(settings);

        verify(task).cancel();
        verify(bukkitService, times(1)).runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong());
    }

    @Test
    void shouldKeepRemindingOtherPlayersAfterOneMessageFailure() {
        given(settings.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(true);
        given(settings.getProperty(EmailSettings.DELAY_RECALL)).willReturn(5);
        given(dataSource.getLoggedPlayersWithEmptyMail()).willReturn(Arrays.asList("bobby", "alice"));
        Player bobby = mock(Player.class);
        Player alice = mock(Player.class);
        given(bukkitService.getPlayerExact("bobby")).willReturn(bobby);
        given(bukkitService.getPlayerExact("alice")).willReturn(alice);
        doThrow(new IllegalStateException("mail failure")).when(messages)
            .send(bobby, MessageKey.ADD_EMAIL_MESSAGE);
        onStartupTasks.scheduleRecallEmailTask();
        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(bukkitService).runTaskTimerAsynchronously(taskCaptor.capture(), anyLong(), anyLong());

        // Two runs of the same recurring task must both process every player.
        taskCaptor.getValue().run();
        taskCaptor.getValue().run();
        ArgumentCaptor<Runnable> regionCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(bukkitService, times(2)).runOnGlobalRegion(regionCaptor.capture());
        for (Runnable reminders : regionCaptor.getAllValues()) {
            reminders.run();
        }

        verify(messages, times(2)).send(bobby, MessageKey.ADD_EMAIL_MESSAGE);
        verify(messages, times(2)).send(alice, MessageKey.ADD_EMAIL_MESSAGE);
    }

    @Test
    void shouldSurviveDataSourceFailureInRecurringTask() {
        given(settings.getProperty(EmailSettings.RECALL_PLAYERS)).willReturn(true);
        given(settings.getProperty(EmailSettings.DELAY_RECALL)).willReturn(5);
        given(dataSource.getLoggedPlayersWithEmptyMail()).willThrow(new IllegalStateException("database down"));
        onStartupTasks.scheduleRecallEmailTask();
        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(bukkitService).runTaskTimerAsynchronously(taskCaptor.capture(), anyLong(), anyLong());

        assertDoesNotThrow(() -> {
            taskCaptor.getValue().run();
            taskCaptor.getValue().run();
        });
        verify(bukkitService, never()).runOnGlobalRegion(any(Runnable.class));
    }
}
