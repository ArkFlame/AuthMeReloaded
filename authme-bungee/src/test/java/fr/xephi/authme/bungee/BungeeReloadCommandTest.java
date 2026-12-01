package fr.xephi.authme.bungee;

import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.BaseComponent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;
import java.util.StringJoiner;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class BungeeReloadCommandTest {

    @Mock
    private BungeeConfigManager configManager;
    @Mock
    private BungeeProxyBridge proxyBridge;
    @Mock
    private CommandSender commandSender;

    @Test
    void shouldReloadConfigAndProxyBridge() {
        BungeeProxyConfiguration configuration = configuration();
        given(configManager.reload()).willReturn(configuration);
        given(proxyBridge.reload(configuration)).willReturn(true);

        BungeeReloadCommand command = new BungeeReloadCommand(configManager, proxyBridge);
        command.execute(commandSender, new String[0]);

        verify(proxyBridge).reload(configuration);
        assertTrue(text(command).contains("configuration reloaded!"));
    }

    @Test
    void shouldNotReportSuccessWhenBridgeDidNotReload() {
        BungeeProxyConfiguration configuration = configuration();
        given(configManager.reload()).willReturn(configuration);
        given(proxyBridge.reload(configuration)).willReturn(false);

        BungeeReloadCommand command = new BungeeReloadCommand(configManager, proxyBridge);
        command.execute(commandSender, new String[0]);

        String message = text(command);
        assertFalse(message.contains("configuration reloaded!"), "a shut-down bridge must not report success");
        assertTrue(message.contains("not reloaded"));
    }

    private String text(BungeeReloadCommand command) {
        ArgumentCaptor<BaseComponent[]> captor = ArgumentCaptor.forClass(BaseComponent[].class);
        verify(commandSender).sendMessage(captor.capture());
        StringJoiner joiner = new StringJoiner("");
        for (BaseComponent component : captor.getValue()) {
            joiner.add(component.toPlainText());
        }
        return joiner.toString();
    }

    private static BungeeProxyConfiguration configuration() {
        return new BungeeProxyConfiguration(
            Set.of("lobby"), false, true, Set.of("/login"), true, true,
            "Authentication required.", true, false, "", "", "", false);
    }
}
