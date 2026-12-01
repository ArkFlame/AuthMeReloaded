package fr.xephi.authme.listener;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.UUID;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

class ViaVersionSupportTest {

    @BeforeEach
    void resetPresenceCache() throws ReflectiveOperationException {
        Field presence = ViaVersionSupport.class.getDeclaredField("viaVersionPresent");
        presence.setAccessible(true);
        presence.setBoolean(null, false);
    }

    @Test
    void cachesPluginPresenceAfterFirstLookup() {
        PluginManager pluginManager = mock(PluginManager.class);
        given(pluginManager.getPlugin("ViaVersion")).willReturn(mock(Plugin.class));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE))) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);

            ViaVersionSupport.getProtocolVersion(UUID.randomUUID());
            ViaVersionSupport.getProtocolVersion(UUID.randomUUID());

            // Presence is stable, so the second probe skips both the plugin and Bukkit lookups.
            verify(pluginManager, times(1)).getPlugin("ViaVersion");
            bukkit.verify(Bukkit::getPluginManager, times(1));
        }
    }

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
