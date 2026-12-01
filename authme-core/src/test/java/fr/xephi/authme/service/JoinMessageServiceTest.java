package fr.xephi.authme.service;

import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class JoinMessageServiceTest {

    @Test
    void shouldDropMessageRegardlessOfNameCasing() {
        BukkitService bukkitService = mock(BukkitService.class);
        JoinMessageService service = new JoinMessageService(bukkitService);

        service.putMessage("bobby", "Bobby joined");
        service.removeMessage("Bobby");
        service.sendMessage("bobby");

        verify(bukkitService, never()).broadcastMessage("Bobby joined");
    }

    @Test
    void shouldBroadcastStoredMessageOnce() {
        BukkitService bukkitService = mock(BukkitService.class);
        JoinMessageService service = new JoinMessageService(bukkitService);

        service.putMessage("bobby", "Bobby joined");
        service.sendMessage("Bobby");
        service.sendMessage("bobby");

        verify(bukkitService).broadcastMessage("Bobby joined");
    }

    @Test
    void shouldIgnoreBlankNamesAndNullMessages() {
        BukkitService bukkitService = mock(BukkitService.class);
        JoinMessageService service = new JoinMessageService(bukkitService);

        service.putMessage(null, "ignored");
        service.putMessage("  ", "ignored");
        service.putMessage("bobby", null);
        service.removeMessage(null);
        service.sendMessage(null);
        service.sendMessage("  ");
        service.sendMessage("bobby");

        verify(bukkitService, never()).broadcastMessage(anyString());
    }
}
