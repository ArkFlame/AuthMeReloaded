package fr.xephi.authme.task;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link MessageTask}.
 */
class MessageTaskTest {

    @Test
    void shouldSendConfiguredLinesToOnlinePlayer() {
        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        String[] lines = {"first", "second"};

        new MessageTask(player, lines).run();

        verify(player).sendMessage(lines);
    }

    @Test
    void shouldNotSendToOfflinePlayer() {
        Player player = mock(Player.class);

        new MessageTask(player, new String[]{"first"}).run();

        verify(player, never()).sendMessage(any(String[].class));
    }

    @Test
    void shouldNotSendWhenMuted() {
        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        MessageTask task = new MessageTask(player, new String[]{"first"});
        task.setMuted(true);

        task.run();

        verify(player, never()).sendMessage(any(String[].class));
    }

    @Test
    void shouldNotLetSendFailureEscapeRepeatingTask() {
        Player player = mock(Player.class);
        given(player.isOnline()).willReturn(true);
        given(player.getName()).willReturn("Tester");
        doThrow(new IllegalStateException("send failed")).when(player).sendMessage(any(String[].class));
        MessageTask task = new MessageTask(player, new String[]{"first"});

        assertDoesNotThrow(task::run);

        verify(player).sendMessage(any(String[].class));
    }
}
