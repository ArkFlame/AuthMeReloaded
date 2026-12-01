package fr.xephi.authme.task;

import fr.xephi.authme.data.auth.PlayerCache;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link TimeoutTask}.
 */
class TimeoutTaskTest {

    @Test
    void shouldKickUnauthenticatedPlayer() {
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Tester");
        PlayerCache playerCache = mock(PlayerCache.class);

        new TimeoutTask(player, "timeout", playerCache).run();

        verify(player).kickPlayer("timeout");
    }

    @Test
    void shouldNotKickAuthenticatedPlayer() {
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Tester");
        PlayerCache playerCache = mock(PlayerCache.class);
        given(playerCache.isAuthenticated("Tester")).willReturn(true);

        new TimeoutTask(player, "timeout", playerCache).run();

        verify(player, never()).kickPlayer("timeout");
    }

    @Test
    void shouldNotLetKickFailureEscape() {
        Player player = mock(Player.class);
        given(player.getName()).willReturn("Tester");
        doThrow(new IllegalStateException("player offline")).when(player).kickPlayer("timeout");
        PlayerCache playerCache = mock(PlayerCache.class);

        assertDoesNotThrow(() -> new TimeoutTask(player, "timeout", playerCache).run());

        verify(player).kickPlayer("timeout");
    }
}
