package fr.xephi.authme.task;

import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link PeriodicTaskRegistry}.
 */
@ExtendWith(MockitoExtension.class)
class PeriodicTaskRegistryTest {

    @Mock
    private BukkitService bukkitService;
    @Mock
    private CancellableTask asyncHandle;
    @Mock
    private CancellableTask entityHandle;
    @Mock
    private Entity entity;

    @Test
    void shouldNotScheduleDuplicateForSameKey() {
        LongSupplier interval = mock(LongSupplier.class);
        given(interval.getAsLong()).willReturn(20L);
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), eq(5L), eq(20L)))
            .willReturn(asyncHandle);
        PeriodicTaskRegistry registry = new PeriodicTaskRegistry(bukkitService);
        Runnable task = () -> { };

        CancellableTask first = registry.registerAsync("cleanup", task, 5L, interval);
        CancellableTask second = registry.registerAsync("cleanup", task, 5L, interval);

        assertSame(asyncHandle, first);
        assertSame(first, second);
        verify(bukkitService, times(1)).runTaskTimerAsynchronously(task, 5L, 20L);
        verify(interval, times(1)).getAsLong();
    }

    @Test
    void shouldCancelEveryTrackedTaskOnShutdownAndRejectLateRegistration() {
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong()))
            .willReturn(asyncHandle);
        given(bukkitService.runTaskTimer(any(Entity.class), any(Runnable.class), anyLong(), anyLong()))
            .willReturn(entityHandle);
        PeriodicTaskRegistry registry = new PeriodicTaskRegistry(bukkitService);
        LongSupplier interval = () -> 10L;
        Runnable task = () -> { };
        registry.registerAsync("cleanup", task, 10L, interval);
        registry.registerOnEntity("message", entity, task, 1L, interval);

        registry.close();
        registry.close();

        verify(asyncHandle, times(1)).cancel();
        verify(entityHandle, times(1)).cancel();
        assertTrue(registry.isClosed());
        assertNull(registry.registerAsync("late", task, 1L, interval));
        assertNull(registry.registerOnEntity("late", entity, task, 1L, interval));
        verify(bukkitService, times(1)).runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong());
        verify(bukkitService, times(1)).runTaskTimer(any(Entity.class), any(Runnable.class), anyLong(), anyLong());
    }

    @Test
    void shouldReadIntervalOnlyAtRegistration() {
        AtomicInteger reads = new AtomicInteger();
        LongSupplier interval = () -> {
            reads.incrementAndGet();
            return 30L;
        };
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), eq(30L), eq(30L)))
            .willReturn(asyncHandle);
        PeriodicTaskRegistry registry = new PeriodicTaskRegistry(bukkitService);
        Runnable task = () -> { };

        registry.registerAsync("cleanup", task, 30L, interval);
        assertEquals(30L, registry.getPeriodTicks("cleanup"));
        for (int i = 0; i < 5; ++i) {
            task.run();
        }
        assertEquals(1, reads.get());

        registry.cancel("cleanup");
        registry.registerAsync("cleanup", task, 30L, interval);
        assertEquals(2, reads.get());
        assertEquals(30L, registry.getPeriodTicks("cleanup"));
        verify(bukkitService, times(2)).runTaskTimerAsynchronously(task, 30L, 30L);
    }

    @Test
    void shouldCancelRemainingTasksWhenOneHandleFails() {
        CancellableTask failingHandle = mock(CancellableTask.class);
        doThrow(new IllegalStateException("cancel failed")).when(failingHandle).cancel();
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), anyLong(), anyLong()))
            .willReturn(failingHandle, asyncHandle);
        PeriodicTaskRegistry registry = new PeriodicTaskRegistry(bukkitService);
        Runnable task = () -> { };
        registry.registerAsync("first", task, 1L, () -> 5L);
        registry.registerAsync("second", task, 1L, () -> 5L);

        assertDoesNotThrow(registry::close);

        verify(failingHandle).cancel();
        verify(asyncHandle).cancel();
        assertTrue(registry.isClosed());
    }

    @Test
    void shouldKeepIntervalsPerKey() {
        given(bukkitService.runTaskTimerAsynchronously(any(Runnable.class), anyLong(), eq(15L)))
            .willReturn(asyncHandle);
        given(bukkitService.runTaskTimer(any(Entity.class), any(Runnable.class), anyLong(), eq(45L)))
            .willReturn(entityHandle);
        PeriodicTaskRegistry registry = new PeriodicTaskRegistry(bukkitService);
        Runnable task = () -> { };

        registry.registerAsync("recall", task, 15L, () -> 15L);
        registry.registerOnEntity("message", entity, task, 45L, () -> 45L);

        assertEquals(15L, registry.getPeriodTicks("recall"));
        assertEquals(45L, registry.getPeriodTicks("message"));
        verify(bukkitService).runTaskTimerAsynchronously(task, 15L, 15L);
        verify(bukkitService).runTaskTimer(entity, task, 45L, 45L);
        verify(asyncHandle, never()).cancel();
    }
}
