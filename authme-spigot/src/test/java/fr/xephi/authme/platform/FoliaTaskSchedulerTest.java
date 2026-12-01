package fr.xephi.authme.platform;

import fr.xephi.authme.AuthMe;
import io.papermc.paper.threadedregions.scheduler.EntityScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Server;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockMakers;

import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

class FoliaTaskSchedulerTest {

    private final FoliaTaskScheduler scheduler = new FoliaTaskScheduler();

    @Test
    void doesNotSubmitTaskAfterPluginDisable() {
        AuthMe plugin = enabledPlugin(false);
        Entity entity = mock(Entity.class);
        EntityScheduler entityScheduler = mock(EntityScheduler.class);
        given(entity.getScheduler()).willReturn(entityScheduler);
        Runnable task = mock(Runnable.class);

        scheduler.runOnEntityThread(plugin, entity, task);
        scheduler.runDelayedOnEntityThread(plugin, entity, task, 1L);
        scheduler.runAtFixedRateOnEntityThread(plugin, entity, task, 1L, 1L);

        verify(entityScheduler, never()).run(any(), any(), any());
        verify(entityScheduler, never()).runDelayed(any(), any(), any(), anyLong());
        verify(entityScheduler, never()).runAtFixedRate(any(), any(), any(), anyLong(), anyLong());
    }

    @Test
    void shutdownCancelsTrackedTasksOnlyOnce() {
        AuthMe plugin = enabledPlugin(true);
        Entity entity = mock(Entity.class);
        EntityScheduler entityScheduler = mock(EntityScheduler.class);
        ScheduledTask scheduledTask = mock(ScheduledTask.class);
        given(entity.getScheduler()).willReturn(entityScheduler);
        given(entityScheduler.run(any(), any(), isNull())).willReturn(scheduledTask);

        scheduler.runOnEntityThread(plugin, entity, mock(Runnable.class));
        scheduler.shutdown();
        scheduler.shutdown();

        verify(scheduledTask, times(1)).cancel();
    }

    @Test
    void cancelledTaskIsRemovedFromTracker() {
        AuthMe plugin = enabledPlugin(true);
        Entity entity = mock(Entity.class);
        EntityScheduler entityScheduler = mock(EntityScheduler.class);
        ScheduledTask first = mock(ScheduledTask.class);
        ScheduledTask second = mock(ScheduledTask.class);
        given(entity.getScheduler()).willReturn(entityScheduler);
        given(entityScheduler.runDelayed(any(), any(), isNull(), anyLong())).willReturn(first, second);

        scheduler.runDelayedOnEntityThread(plugin, entity, mock(Runnable.class), 1L).cancel();
        scheduler.runDelayedOnEntityThread(plugin, entity, mock(Runnable.class), 1L);
        scheduler.shutdown();

        verify(first, times(1)).cancel();
        verify(second, times(1)).cancel();
    }

    @Test
    void oneShotTaskIsRemovedAfterItRuns() {
        AuthMe plugin = enabledPlugin(true);
        Entity entity = mock(Entity.class);
        EntityScheduler entityScheduler = mock(EntityScheduler.class);
        ScheduledTask scheduledTask = mock(ScheduledTask.class);
        given(entity.getScheduler()).willReturn(entityScheduler);
        given(entityScheduler.run(any(), any(), isNull())).willReturn(scheduledTask);

        scheduler.runOnEntityThread(plugin, entity, mock(Runnable.class));
        ArgumentCaptor<Consumer<ScheduledTask>> captor = consumerCaptor();
        verify(entityScheduler).run(any(), captor.capture(), isNull());

        captor.getValue().accept(scheduledTask);
        scheduler.shutdown();

        verify(scheduledTask, never()).cancel();
    }

    @Test
    void repeatingTaskStaysTrackedUntilCancelled() {
        AuthMe plugin = enabledPlugin(true);
        Entity entity = mock(Entity.class);
        EntityScheduler entityScheduler = mock(EntityScheduler.class);
        ScheduledTask scheduledTask = mock(ScheduledTask.class);
        given(entity.getScheduler()).willReturn(entityScheduler);
        given(entityScheduler.runAtFixedRate(any(), any(), isNull(), anyLong(), anyLong()))
            .willReturn(scheduledTask);

        scheduler.runAtFixedRateOnEntityThread(plugin, entity, mock(Runnable.class), 1L, 1L);
        ArgumentCaptor<Consumer<ScheduledTask>> captor = consumerCaptor();
        verify(entityScheduler).runAtFixedRate(any(), captor.capture(), isNull(), anyLong(), anyLong());

        captor.getValue().accept(scheduledTask);
        scheduler.shutdown();

        verify(scheduledTask, times(1)).cancel();
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<Consumer<ScheduledTask>> consumerCaptor() {
        return ArgumentCaptor.forClass(Consumer.class);
    }

    private static AuthMe enabledPlugin(boolean enabled) {
        AuthMe plugin = mock(AuthMe.class, withSettings().mockMaker(MockMakers.INLINE));
        given(plugin.isEnabled()).willReturn(enabled);
        if (enabled) {
            Server server = mock(Server.class);
            PluginManager pluginManager = mock(PluginManager.class);
            given(plugin.getServer()).willReturn(server);
            given(server.getPluginManager()).willReturn(pluginManager);
        }
        return plugin;
    }
}
