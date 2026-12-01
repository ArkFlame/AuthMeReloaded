package fr.xephi.authme.initialization;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.datasource.DataSourceType;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link DataSourceProvider}.
 */
@ExtendWith({MockitoExtension.class, StartupTestExtension.class})
class DataSourceProviderTest {

    @Mock
    private Settings settings;
    @Mock
    private BukkitService bukkitService;

    private TestProvider provider;
    private DataSource dataSource;
    private CancellableTask warningTask;

    @BeforeEach
    void setup() {
        provider = new TestProvider();
        dataSource = mock(DataSource.class);
        warningTask = mock(CancellableTask.class);
        provider.dataSourceStub = dataSource;
        ReflectionTestUtils.setField(DataSourceProvider.class, provider, "settings", settings);
        ReflectionTestUtils.setField(DataSourceProvider.class, provider, "bukkitService", bukkitService);
        given(settings.getProperty(DatabaseSettings.BACKEND)).willReturn(DataSourceType.SQLITE);
        given(settings.getProperty(DatabaseSettings.USE_CACHING)).willReturn(false);
        lenient().when(bukkitService.runTaskAsynchronously(any(Runnable.class))).thenReturn(warningTask);
    }

    @Test
    void shouldCreateDataSourceOnlyOnce() {
        assertSame(dataSource, provider.get());
        assertSame(dataSource, provider.get());

        verify(bukkitService, times(1)).runTaskAsynchronously(any(Runnable.class));
    }

    @Test
    void shouldCloseBaseDataSourceWhenWrappingFails() {
        // The base data source is already open; a failure while wrapping it must not leak the connection.
        given(settings.getProperty(DatabaseSettings.USE_CACHING))
            .willThrow(new IllegalStateException("bad config"));

        assertThrows(IllegalStateException.class, () -> provider.get());

        verify(dataSource).closeConnection();
    }

    @Test
    void shouldCancelStartupTaskOnRepeatedShutdown() {
        provider.get();

        provider.cancelPendingTasks();
        provider.cancelPendingTasks();

        verify(warningTask).cancel();
    }

    private static class TestProvider extends DataSourceProvider {
        private DataSource dataSourceStub;

        @Override
        protected DataSource createBaseDataSource(DataSourceType dataSourceType) {
            return dataSourceStub;
        }
    }
}
