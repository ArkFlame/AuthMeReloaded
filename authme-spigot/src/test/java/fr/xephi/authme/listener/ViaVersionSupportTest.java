package fr.xephi.authme.listener;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

class ViaVersionSupportTest {

    @BeforeEach
    void clearCachedState() {
        ViaVersionSupport.reset();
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

    @Test
    void invocationFailureClearsAccessorAndForcesRediscovery() throws ReflectiveOperationException {
        PluginManager pluginManager = mock(PluginManager.class);
        given(pluginManager.getPlugin("ViaVersion")).willReturn(mock(Plugin.class));
        setField("viaVersionPresent", true);
        setField("accessor", detachedAccessor());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE))) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);

            assertThat(ViaVersionSupport.getProtocolVersion(UUID.randomUUID()), is(-1));
            assertThat(getField("accessor"), is(nullValue()));
            assertThat(getField("viaVersionPresent"), is(false));
            // The failing call itself skips the lookup (presence was cached); clearing the flag
            // is what makes a later probe re-check the plugin.
            verify(pluginManager, times(0)).getPlugin("ViaVersion");

            assertThat(ViaVersionSupport.getProtocolVersion(UUID.randomUUID()), is(-1));
            verify(pluginManager, times(1)).getPlugin("ViaVersion");
        }
    }

    @Test
    void pluginDisappearanceResetsPresence() throws ReflectiveOperationException {
        PluginManager pluginManager = mock(PluginManager.class);
        given(pluginManager.getPlugin("ViaVersion")).willReturn(null);
        setField("viaVersionPresent", true);
        setField("accessor", detachedAccessor());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, withSettings().mockMaker(MockMakers.INLINE))) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);

            assertThat(ViaVersionSupport.getProtocolVersion(UUID.randomUUID()), is(-1));
            assertThat(getField("viaVersionPresent"), is(false));
            assertThat(getField("accessor"), is(nullValue()));

            // A later probe keeps asking for the plugin instead of trusting the stale true flag.
            assertThat(ViaVersionSupport.getProtocolVersion(UUID.randomUUID()), is(-1));
            assertThat(getField("viaVersionPresent"), is(false));
            verify(pluginManager, times(1)).getPlugin("ViaVersion");
        }
    }

    @Test
    void resetClearsCachedStateAfterShutdown() throws ReflectiveOperationException {
        setField("viaVersionPresent", true);
        setField("accessor", detachedAccessor());

        ViaVersionSupport.reset();

        assertThat(getField("viaVersionPresent"), is(false));
        assertThat(getField("accessor"), is(nullValue()));
    }

    private static Object detachedAccessor() throws ReflectiveOperationException {
        Method getApi = DetachedApi.class.getMethod("getApi");
        Method getPlayerVersion = DetachedApi.class.getMethod("getPlayerVersion", UUID.class);
        Class<?> type = Class.forName("fr.xephi.authme.listener.ViaVersionSupport$Accessor");
        Constructor<?> constructor = type.getDeclaredConstructor(Method.class, Method.class);
        constructor.setAccessible(true);
        return constructor.newInstance(getApi, getPlayerVersion);
    }

    private static void setField(String name, Object value) throws ReflectiveOperationException {
        field(name).set(null, value);
    }

    private static Object getField(String name) throws ReflectiveOperationException {
        return field(name).get(null);
    }

    private static Field field(String name) throws ReflectiveOperationException {
        Field result = ViaVersionSupport.class.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    /** Stands in for a ViaVersion handle whose classloader was detached by an unload/reload. */
    private static final class DetachedApi {
        public static DetachedApi getApi() {
            return new DetachedApi();
        }

        public int getPlayerVersion(UUID playerId) {
            throw new IllegalStateException("detached classloader");
        }
    }
}
