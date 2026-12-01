package fr.xephi.authme.initialization;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.datasource.DataSourceType;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CancellableTask;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link DataSourceProvider}.
 */
@ExtendWith(MockitoExtension.class)
class DataSourceProviderTest {

    @Mock
    private Settings settings;
    @Mock
    private BukkitService bukkitService;

    private TestProvider provider;
    private DataSource dataSource;
    private CancellableTask warningTask;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void setup() throws Exception {
        provider = new TestProvider();
        dataSource = mock(DataSource.class);
        warningTask = mock(CancellableTask.class);
        provider.dataSourceStub = dataSource;
        setField("settings", settings);
        setField("bukkitService", bukkitService);
        given(settings.getProperty(DatabaseSettings.BACKEND)).willReturn(DataSourceType.SQLITE);
        given(settings.getProperty(DatabaseSettings.USE_CACHING)).willReturn(false);
        given(bukkitService.runTaskAsynchronously(any(Runnable.class))).willReturn(warningTask);
    }

    @Test
    void shouldCreateDataSourceOnlyOnce() {
        assertSame(dataSource, provider.get());
        assertSame(dataSource, provider.get());

        verify(bukkitService, times(1)).runTaskAsynchronously(any(Runnable.class));
    }

    @Test
    void shouldCancelStartupTaskOnRepeatedShutdown() {
        provider.get();

        provider.cancelPendingTasks();
        provider.cancelPendingTasks();

        verify(warningTask).cancel();
    }

    private void setField(String name, Object value) throws Exception {
        Field field = DataSourceProvider.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(provider, value);
    }

    private static class TestProvider extends DataSourceProvider {
        private DataSource dataSourceStub;

        @Override
        protected DataSource createBaseDataSource(DataSourceType dataSourceType) {
            return dataSourceStub;
        }
    }
}
