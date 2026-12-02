package fr.xephi.authme.service;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.events.RestoreSessionEvent;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.function.Function;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static fr.xephi.authme.process.ProcessTestFixtures.mockPlayer;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Verifies that a pending premium enrollment suspends session login (#3129).
 */
class SessionServicePendingPremiumTest extends SessionServiceTestFixture {

    @BeforeEach
    void createSessionService() {
        createService(30, pendingPremiumCache);
    }

    @Test
    void shouldNotResumeSessionWhilePremiumIsPending() {
        // given
        String name = "Bobby";
        Player player = mockPlayerWithName(name);
        given(pendingPremiumCache.isPending(name)).willReturn(true);

        // when
        boolean result = sessionService.canResumeSession(player);

        // then
        assertThat(result, equalTo(false));
        verify(pendingPremiumCache).isPending(name);
        verifyNoInteractions(dataSource);
    }

    @Test
    void shouldResumeSessionWhenNoPremiumIsPending() {
        // given
        String name = "Bobby";
        String ip = "127.3.12.15";
        Player player = mockPlayer(name, ip);
        given(dataSource.hasSession(name)).willReturn(true);
        given(dataSource.getAuth(name)).willReturn(PlayerAuth.builder()
            .name(name)
            .lastLogin(System.currentTimeMillis() - 60 * 1000)
            .lastIp(ip).build());
        given(bukkitService.createAndCallEvent(any(Function.class)))
            .willReturn(new RestoreSessionEvent(player, false));

        // when
        boolean result = sessionService.canResumeSession(player);

        // then
        assertThat(result, equalTo(true));
        verify(pendingPremiumCache).isPending(name);
        verify(dataSource).setUnlogged(name);
        verify(dataSource).revokeSession(name);
    }

}
