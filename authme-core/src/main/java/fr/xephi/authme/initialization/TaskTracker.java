package fr.xephi.authme.initialization;

import fr.xephi.authme.service.CancellableTask;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps track of the tasks started by an initialization component so that they can all be
 * cancelled when the component is shut down. Cancelling is idempotent: a task registered after
 * shutdown is cancelled immediately instead of being kept alive.
 */
final class TaskTracker implements AutoCloseable {

    private final List<CancellableTask> tasks = new ArrayList<>();
    private boolean closed;

    /**
     * Registers a task, or cancels it right away if this tracker is already closed.
     *
     * @param task the task handle (may be null, in which case nothing is done)
     */
    synchronized void track(CancellableTask task) {
        if (task == null) {
            return;
        }
        if (closed) {
            task.cancel();
            return;
        }
        tasks.add(task);
    }

    /** Cancels every registered task. Repeated calls have no effect. */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (CancellableTask task : tasks) {
            task.cancel();
        }
        tasks.clear();
    }

    /**
     * @return true if {@link #close()} has been called
     */
    synchronized boolean isClosed() {
        return closed;
    }
}
