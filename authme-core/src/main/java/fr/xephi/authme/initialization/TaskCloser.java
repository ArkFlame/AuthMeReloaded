package fr.xephi.authme.initialization;

import com.google.common.annotations.VisibleForTesting;
import fr.xephi.authme.AuthMe;
import fr.xephi.authme.datasource.DataSource;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitWorker;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Waits for asynchronous tasks to complete before closing the data source
 * so the plugin can shut down properly.
 */
public class TaskCloser implements Runnable {

    private final BukkitScheduler scheduler;
    private final Logger logger;
    private final AuthMe plugin;
    private final DataSource dataSource;
    private final AtomicBoolean closed = new AtomicBoolean();

    /**
     * Constructor.
     *
     * @param plugin the plugin instance
     * @param dataSource the data source (nullable)
     */
    public TaskCloser(AuthMe plugin, DataSource dataSource) {
        this.scheduler = plugin.getServer().getScheduler();
        this.logger = plugin.getLogger();
        this.plugin = plugin;
        this.dataSource = dataSource;
    }

    @Override
    public void run() {
        // onDisable can be invoked more than once; only the first invocation may wait and close.
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            List<Integer> pendingTasks = pendingWorkerIds();
            logger.log(Level.INFO, "Waiting for {0} tasks to finish", pendingTasks.size());
            int progress = 0;
            final int total = pendingTasks.size();

            //one minute + some time checking the running state
            int tries = 60;
            while (tries > 0 && !pendingTasks.isEmpty()) {
                try {
                    sleep();
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                    break;
                }

                for (Iterator<Integer> iterator = pendingTasks.iterator(); iterator.hasNext(); ) {
                    int taskId = iterator.next();
                    if (!scheduler.isCurrentlyRunning(taskId)) {
                        iterator.remove();
                        progress++;
                        logger.log(Level.INFO, "Progress: {0} / {1}", new Object[]{progress, total});
                    }
                }

                tries--;
            }

            if (tries <= 0 && !pendingTasks.isEmpty()) {
                logger.log(Level.INFO, "Async tasks times out after too many tries {0}", pendingTasks);
            }
        } finally {
            // Close the data source even if polling the scheduler fails unexpectedly
            if (dataSource != null) {
                dataSource.closeConnection();
            }
        }
    }

    /** Folia's scheduler rejects worker queries: there is nothing to wait for there, the data source is still closed. */
    private List<Integer> pendingWorkerIds() {
        try {
            return scheduler.getActiveWorkers().stream()
                .filter(worker -> worker.getOwner().equals(plugin) && !scheduler.isQueued(worker.getTaskId()))
                .map(BukkitWorker::getTaskId)
                .collect(Collectors.toList());
        } catch (UnsupportedOperationException e) {
            return new ArrayList<>();
        }
    }

    /** Makes the current thread sleep for one second. */
    @VisibleForTesting
    void sleep() throws InterruptedException {
        Thread.sleep(1000);
    }
}
