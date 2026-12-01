package fr.xephi.authme.listener;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.withSettings;

class ViaVersionSupportTest {

    @Test
    void returnsUnknownWhenViaVersionIsMissing() {
        PluginManager pluginManager = mock(PluginManager.class);
        given(pluginManager.getPlugin("ViaVersion")).willReturn(null);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE))) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);

            assertThat(ViaVersionSupport.getProtocolVersion(UUID.randomUUID()), is(-1));
        }
    }

    @Test
    void returnsUnknownWhenViaVersionApiCannotBeResolved() {
        PluginManager pluginManager = mock(PluginManager.class);
        given(pluginManager.getPlugin("ViaVersion")).willReturn(mock(Plugin.class));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE))) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);

            // ViaVersion is not on the test classpath, so the reflective probe degrades gracefully.
            assertThat(ViaVersionSupport.getProtocolVersion(UUID.randomUUID()), is(-1));
        }
    }
}
