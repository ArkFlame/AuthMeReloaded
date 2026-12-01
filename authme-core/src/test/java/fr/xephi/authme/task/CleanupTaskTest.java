package fr.xephi.authme.task;

import ch.jalu.injector.factory.SingletonStore;
import fr.xephi.authme.initialization.HasCleanup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static java.util.Arrays.asList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link CleanupTask}.
 */
@ExtendWith(MockitoExtension.class)
class CleanupTaskTest {

    @InjectMocks
    private CleanupTask cleanupTask;

    @Mock
    private SingletonStore<HasCleanup> hasCleanupStore;

    @Test
    void shouldPerformCleanup() {
        List<HasCleanup> services = asList(mock(HasCleanup.class), mock(HasCleanup.class), mock(HasCleanup.class));
        given(hasCleanupStore.retrieveAllOfType()).willReturn(services);

        cleanupTask.run();

        for (HasCleanup service : services) {
            verify(service).performCleanup();
        }
    }

    @Test
    void shouldCleanRemainingServicesAfterOneFails() {
        HasCleanup failing = mock(HasCleanup.class);
        HasCleanup succeeding = mock(HasCleanup.class);
        doThrow(new IllegalStateException("cleanup failed")).when(failing).performCleanup();
        given(hasCleanupStore.retrieveAllOfType()).willReturn(asList(failing, succeeding));

        cleanupTask.run();

        verify(succeeding).performCleanup();
    }
}
