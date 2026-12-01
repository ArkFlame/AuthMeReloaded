package fr.xephi.authme.listener;

import com.destroystokyo.paper.profile.PlayerProfile;
import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.service.PendingPremiumCache;
import fr.xephi.authme.service.SessionService;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.withSettings;

class PreJoinDialogGateTest {

    @Test
    void skipsUnsupportedClientBeforeAnyDatabaseLookup() {
        PlayerConfigurationConnection connection = mock(PlayerConfigurationConnection.class);
        PlayerProfile profile = mock(PlayerProfile.class);
        given(connection.getProfile()).willReturn(profile);
        given(profile.getId()).willReturn(UUID.randomUUID());
        PlayerCache playerCache = mock(PlayerCache.class);
        ProxySessionManager proxySessionManager = mock(ProxySessionManager.class);
        SessionService sessionService = mock(SessionService.class);
        DataSource dataSource = mock(DataSource.class);
        PendingPremiumCache pendingPremiumCache = mock(PendingPremiumCache.class);

        try (MockedStatic<ViaVersionSupport> via = mockStatic(ViaVersionSupport.class,
            withSettings().mockMaker(MockMakers.INLINE))) {
            via.when(() -> ViaVersionSupport.getProtocolVersion(any(UUID.class))).thenReturn(500);

            boolean skip = PreJoinDialogGate.shouldSkipDialogs("bobby", connection, playerCache,
                proxySessionManager, sessionService, dataSource, pendingPremiumCache);

            assertThat(skip, is(true));
            verifyNoInteractions(proxySessionManager, sessionService, dataSource, pendingPremiumCache);
            verify(connection, never()).getClientAddress();
        }
    }

    @Test
    void skipsWholeDialogFlowWhenConnectionIsGone() {
        PlayerCache playerCache = mock(PlayerCache.class);
        ProxySessionManager proxySessionManager = mock(ProxySessionManager.class);
        SessionService sessionService = mock(SessionService.class);
        DataSource dataSource = mock(DataSource.class);
        PendingPremiumCache pendingPremiumCache = mock(PendingPremiumCache.class);

        boolean skip = PreJoinDialogGate.shouldSkipDialogs("bobby", null, playerCache,
            proxySessionManager, sessionService, dataSource, pendingPremiumCache);

        assertThat(skip, is(true));
        verifyNoInteractions(proxySessionManager, sessionService, dataSource, pendingPremiumCache);
    }
}
