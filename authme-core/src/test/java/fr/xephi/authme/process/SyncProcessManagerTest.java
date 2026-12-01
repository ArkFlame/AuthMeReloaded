package fr.xephi.authme.process;

import fr.xephi.authme.process.login.ProcessSyncPlayerLogin;
import fr.xephi.authme.process.logout.ProcessSyncPlayerLogout;
import fr.xephi.authme.process.quit.ProcessSyncPlayerQuit;
import fr.xephi.authme.process.register.ProcessSyncEmailRegister;
import fr.xephi.authme.process.register.ProcessSyncPasswordRegister;
import fr.xephi.authme.service.BukkitService;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link SyncProcessManager}.
 */
@ExtendWith(MockitoExtension.class)
class SyncProcessManagerTest {

    @InjectMocks
    private SyncProcessManager manager;

    @Mock
    private BukkitService bukkitService;
    @Mock
    private ProcessSyncEmailRegister processSyncEmailRegister;
    @Mock
    private ProcessSyncPasswordRegister processSyncPasswordRegister;
    @Mock
    private ProcessSyncPlayerLogin processSyncPlayerLogin;
    @Mock
    private ProcessSyncPlayerLogout processSyncPlayerLogout;
    @Mock
    private ProcessSyncPlayerQuit processSyncPlayerQuit;

    @Test
    void shouldOnlyInvokeSyncProcessWhenItsScheduledTaskRuns() {
        Player player = mock(Player.class);
        List<String> sameIp = List.of("other");

        manager.processSyncPlayerLogin(player, true, sameIp);

        verifyNoInteractions(processSyncPlayerLogin);
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(bukkitService).scheduleSyncTaskFromOptionallyAsyncTask(eq(player), task.capture());
        task.getValue().run();
        verify(processSyncPlayerLogin).processPlayerLogin(player, true, sameIp);
    }

    @Test
    void shouldScheduleQuitWithoutAnEntityBecauseThePlayerMayBeGone() {
        Player player = mock(Player.class);

        manager.processSyncPlayerQuit(player, true);

        verifyNoInteractions(processSyncPlayerQuit);
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(bukkitService).scheduleSyncTaskFromOptionallyAsyncTask(task.capture());
        verify(bukkitService, never()).scheduleSyncTaskFromOptionallyAsyncTask(eq(player), any(Runnable.class));
        task.getValue().run();
        verify(processSyncPlayerQuit).processSyncQuit(player, true);
    }
}
