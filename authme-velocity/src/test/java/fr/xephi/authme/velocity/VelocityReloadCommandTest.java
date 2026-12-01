package fr.xephi.authme.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class VelocityReloadCommandTest {

    @Test
    void shouldKeepBridgeUsableAndReportFailureWhenReloadFails() {
        VelocityConfigManager configManager = mock(VelocityConfigManager.class);
        VelocityProxyBridge bridge = mock(VelocityProxyBridge.class);
        Logger logger = mock(Logger.class);
        SimpleCommand.Invocation invocation = mock(SimpleCommand.Invocation.class);
        CommandSource source = mock(CommandSource.class);
        given(invocation.source()).willReturn(source);
        given(configManager.reload()).willThrow(new IllegalStateException("malformed config.yml"));

        VelocityReloadCommand command = new VelocityReloadCommand(configManager, bridge, logger);

        // A malformed config must not escape the command or partially reset the live bridge.
        assertDoesNotThrow(() -> command.execute(invocation));
        verify(bridge, never()).reload(any());
        verify(source).sendMessage(any(Component.class));
        verify(logger).error(any(String.class), any(IllegalStateException.class));
    }
}
