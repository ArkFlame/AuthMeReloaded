package fr.xephi.authme.service;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SpawnLoader;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
/**
 * Shared mocks for {@link TeleportationService} tests.
 */
@ExtendWith(MockitoExtension.class)
abstract class TeleportationServiceTestFixture {
    @Mock
    protected Settings settings;
    @Mock
    protected BukkitService bukkitService;
    @Mock
    protected SpawnLoader spawnLoader;
    @Mock
    protected PlayerCache playerCache;
    @Mock
    protected DataSource dataSource;
}
