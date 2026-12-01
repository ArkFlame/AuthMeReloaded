package fr.xephi.authme.listener;

import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerSignOpenEvent;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static fr.xephi.authme.listener.SignListenerTestSupport.assertCancelledOnlyWhen;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
public class PlayerSignOpenListenerTest {
    @InjectMocks
    private PlayerSignOpenListener listener;
    @Mock
    private ListenerService listenerService;
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void shouldCancelEventOnlyForUnauthenticatedPlayer(boolean shouldCancel) {
        // PlayerSignOpenEvent#getPlayer is final (PlayerEvent), so use spy on a real instance
        Player player = mock(Player.class);
        PlayerSignOpenEvent event = spy(new PlayerSignOpenEvent(
            player, mock(Sign.class), Side.FRONT, PlayerSignOpenEvent.Cause.UNKNOWN));
        given(listenerService.shouldCancelEvent(player)).willReturn(shouldCancel);
        listener.onPlayerSignOpen(event);
        assertCancelledOnlyWhen(shouldCancel, event);
    }
}
