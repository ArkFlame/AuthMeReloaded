package fr.xephi.authme.initialization;

import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import fr.xephi.authme.AuthMe;
import fr.xephi.authme.datasource.DataSource;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginLogger;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitWorker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.MockMakers;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link TaskCloser}.
 */
@ExtendWith(MockitoExtension.class)
class TaskCloserTest {

    private static final int[] ACTIVE_WORKERS_ID = {2, 5};

    private TaskCloser taskCloser;
    @Mock(mockMaker = MockMakers.INLINE)
    private AuthMe authMe;
    @Mock
    private PluginLogger logger;
    @Mock
    private BukkitScheduler bukkitScheduler;
    @Mock
    private DataSource dataSource;
    @Captor
    private ArgumentCaptor<Integer> taskIds;

    @BeforeEach
    void initAuthMe() {
        Server server = mock(Server.class);
        given(server.getScheduler()).willReturn(bukkitScheduler);
        given(authMe.getServer()).willReturn(server);
        given(authMe.getLogger()).willReturn(logger);
        mockActiveWorkers();
        taskCloser = spy(new TaskCloser(authMe, dataSource));
    }

    @ParameterizedTest
    @CsvSource({"false, 2, 3", "true, 60, 61"})
    void shouldPollUntilTasksAreDone(boolean neverEnding, int expectedSleeps, int expectedChecks)
            throws InterruptedException {
        doNothing().when(taskCloser).sleep(); // avoid sleeping in tests
        given(bukkitScheduler.isCurrentlyRunning(ACTIVE_WORKERS_ID[0])).willReturn(neverEnding);
        // first and second check of the second worker
        given(bukkitScheduler.isCurrentlyRunning(ACTIVE_WORKERS_ID[1])).willReturn(!neverEnding, false);

        taskCloser.run();

        verify(bukkitScheduler, times(3)).isQueued(anyInt());
        verify(bukkitScheduler, times(expectedChecks)).isCurrentlyRunning(taskIds.capture());
        if (!neverEnding) {
            assertThat(taskIds.getAllValues(),
                contains(ACTIVE_WORKERS_ID[0], ACTIVE_WORKERS_ID[1], ACTIVE_WORKERS_ID[1]));
        }
        verify(taskCloser, times(expectedSleeps)).sleep();
        verify(dataSource).closeConnection();
    }

    @Test
    void shouldCloseDataSourceWhenSchedulerCheckFails() throws InterruptedException {
        doNothing().when(taskCloser).sleep(); // avoid sleeping in tests
        given(bukkitScheduler.isCurrentlyRunning(ACTIVE_WORKERS_ID[0]))
            .willThrow(new IllegalStateException("scheduler unavailable"));

        assertThrows(IllegalStateException.class, taskCloser::run);

        verify(taskCloser).sleep();
        verify(dataSource).closeConnection();
    }

    @Test
    void shouldCloseDataSourceWhenTheSchedulerDoesNotSupportListingWorkers() {
        // Folia replaces the Bukkit scheduler with one that rejects worker queries
        given(bukkitScheduler.getActiveWorkers()).willThrow(new UnsupportedOperationException("folia"));

        taskCloser.run();

        verify(dataSource).closeConnection();
    }

    @Test
    void shouldCloseDataSourceWhenListingActiveWorkersFailsUnexpectedly() {
        // A non-Folia scheduler that throws must not skip closeConnection()
        given(bukkitScheduler.getActiveWorkers())
            .willThrow(new IllegalStateException("worker listing failed"));

        assertThrows(IllegalStateException.class, taskCloser::run);

        verify(dataSource).closeConnection();
    }

    @Test
    void shouldCloseDataSourceOnlyOnceOnRepeatedShutdown() throws InterruptedException {
        doNothing().when(taskCloser).sleep(); // avoid sleeping in tests
        given(bukkitScheduler.isCurrentlyRunning(ACTIVE_WORKERS_ID[0])).willReturn(false);
        given(bukkitScheduler.isCurrentlyRunning(ACTIVE_WORKERS_ID[1])).willReturn(false);

        taskCloser.run();
        taskCloser.run();

        verify(taskCloser, times(1)).sleep();
        verify(dataSource, times(1)).closeConnection();
    }

    @Test
    void shouldStopForInterruptedThread() {
        // Run in its own thread so the interrupt flag set by TaskCloser cannot leak into subsequent tests.
        CompletableFuture.runAsync(() -> {
            try {
                shouldStopForInterruptedThread0();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            } finally {
                Thread.interrupted();
            }
        }).join();
    }

    /** Test implementation for {@link #shouldStopForInterruptedThread()}. */
    private void shouldStopForInterruptedThread0() throws InterruptedException {
        taskCloser = spy(new TaskCloser(authMe, null));
        // First two times do nothing, third time throw exception when we sleep
        doNothing().doNothing().doThrow(InterruptedException.class).when(taskCloser).sleep();
        given(bukkitScheduler.isCurrentlyRunning(anyInt())).willReturn(true);

        taskCloser.run();

        verify(bukkitScheduler, times(4)).isCurrentlyRunning(anyInt());
        verify(taskCloser, times(3)).sleep();
    }

    private void mockActiveWorkers() {
        Plugin otherOwner = mock(Plugin.class);
        List<BukkitWorker> tasks = Arrays.asList(
            mockBukkitWorker(authMe, ACTIVE_WORKERS_ID[0], false),
            mockBukkitWorker(otherOwner, 3, false),
            mockBukkitWorker(authMe, ACTIVE_WORKERS_ID[1], false),
            mockBukkitWorker(authMe, 7, true));
        lenient().when(bukkitScheduler.getActiveWorkers()).thenReturn(tasks);
    }

    private BukkitWorker mockBukkitWorker(Plugin owner, int taskId, boolean isQueued) {
        BukkitWorker worker = mock(BukkitWorker.class);
        lenient().when(worker.getOwner()).thenReturn(owner);
        if (owner == authMe) {
            lenient().when(worker.getTaskId()).thenReturn(taskId);
            lenient().when(bukkitScheduler.isQueued(taskId)).thenReturn(isQueued);
        }
        return worker;
    }
}

