package fr.xephi.authme.initialization;

import fr.xephi.authme.service.CancellableTask;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link TaskTracker}.
 */
class TaskTrackerTest {

    @Test
    void shouldCancelEveryTrackedTaskExactlyOnce() {
        TaskTracker tracker = new TaskTracker();
        CancellableTask first = mock(CancellableTask.class);
        CancellableTask second = mock(CancellableTask.class);
        tracker.track(first);
        tracker.track(second);

        tracker.close();
        tracker.close();

        verify(first).cancel();
        verify(second).cancel();
        assertTrue(tracker.isClosed());
    }

    @Test
    void shouldCancelTaskRegisteredAfterShutdownImmediately() {
        TaskTracker tracker = new TaskTracker();
        tracker.close();
        CancellableTask lateTask = mock(CancellableTask.class);

        tracker.track(lateTask);

        verify(lateTask).cancel();
    }

    @Test
    void shouldIgnoreNullTask() {
        TaskTracker tracker = new TaskTracker();

        tracker.track(null);
        tracker.close();

        assertTrue(tracker.isClosed());
    }
}
