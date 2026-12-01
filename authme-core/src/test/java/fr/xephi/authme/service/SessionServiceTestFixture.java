package fr.xephi.authme.service;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.settings.properties.PluginSettings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.mockito.BDDMockito.given;
/**
 * Shared mocks and service creation for {@link SessionService} tests.
 */
@ExtendWith(MockitoExtension.class)
abstract class SessionServiceTestFixture {
    protected SessionService sessionService;
    @Mock
    protected DataSource dataSource;
    @Mock
    protected CommonService commonService;
    @Mock
    protected BukkitService bukkitService;
    @Mock
    protected PermissionsManager permissionsManager;
    @Mock
    protected PendingPremiumCache pendingPremiumCache;
    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }
    protected void createService(int timeoutSeconds, PendingPremiumCache cache) {
        given(commonService.getProperty(PluginSettings.SESSIONS_ENABLED)).willReturn(true);
        given(commonService.getProperty(PluginSettings.SESSIONS_TIMEOUT)).willReturn(timeoutSeconds);
        sessionService = new SessionService(commonService, bukkitService, dataSource, permissionsManager, cache);
    }
}
