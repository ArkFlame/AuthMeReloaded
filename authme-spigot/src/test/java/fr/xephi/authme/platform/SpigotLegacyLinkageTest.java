package fr.xephi.authme.platform;

import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

/**
 * Loads the Java 8 adapters on a simulated Spigot 1.8.8 server where every Paper, Folia, Spigot 1.16+ and
 * Spigot 1.20+ class is missing. Linking and running the adapters must never raise NoClassDefFoundError.
 */
class SpigotLegacyLinkageTest {

    private static final List<String> SPIGOT_1_8_HIDDEN = List.of(
        "io.papermc.", "com.destroystokyo.", "org.bukkit.entity.Hoglin",
        "org.bukkit.event.player.PlayerSignOpenEvent");

    @Test
    void shouldLinkSpigot18AdapterWithoutModernClasses() throws Exception {
        SimulatedServerClassLoader loader = new SimulatedServerClassLoader(SPIGOT_1_8_HIDDEN);
        Object adapter = newAdapter(loader, "fr.xephi.authme.platform.SpigotPlatformAdapter");

        assertThat(invoke(adapter, "getPlatformName"), equalTo("spigot-1.8"));
        assertThat(invoke(adapter, "getCompatibilityError"), nullValue());
        // getListeners() resolves optional listeners by name; it must skip, not fail, on the 1.8 server
        assertThat(invoke(adapter, "getListeners"), not(nullValue()));
    }

    @Test
    void shouldLinkLegacyAdapterAndReportMissingSpawnEvent() throws Exception {
        SimulatedServerClassLoader loader = new SimulatedServerClassLoader(SPIGOT_1_8_HIDDEN);
        Object adapter = newAdapter(loader, "fr.xephi.authme.platform.SpigotLegacyPlatformAdapter");

        assertThat(invoke(adapter, "getPlatformName"), equalTo("spigot-legacy"));
        String error = (String) invoke(adapter, "getCompatibilityError");
        assertThat(error, containsString("Spigot 1.16"));
        assertThat(invoke(adapter, "getListeners"), not(nullValue()));
    }

    private static Object newAdapter(ClassLoader loader, String className) throws Exception {
        return loader.loadClass(className).getConstructor().newInstance();
    }

    private static Object invoke(Object adapter, String methodName) throws Exception {
        try {
            return adapter.getClass().getMethod(methodName).invoke(adapter);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof Exception ? (Exception) e.getCause() : new IllegalStateException(e);
        }
    }
}
