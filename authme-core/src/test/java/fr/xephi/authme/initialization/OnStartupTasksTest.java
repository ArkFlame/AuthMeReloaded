package fr.xephi.authme.initialization;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.EmailSettings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link OnStartupTasks}.
 */
@ExtendWith(MockitoExtension.class)
class OnStartupTasksTest {

    @InjectMocks
    private OnStartupTasks onStartupTasks;

    @Mock
    private DataSource dataSource;
    @Mock
    private Settings settings;
    @Mock
    private BukkitService bukkitService;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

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
}
