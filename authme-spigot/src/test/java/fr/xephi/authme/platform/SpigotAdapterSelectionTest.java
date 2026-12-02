package fr.xephi.authme.platform;

import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;
import java.util.ServiceConfigurationError;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

/**
 * Simulates the runtime adapter selection of {@code AuthMe.loadPlatformAdapter()} for several server lines.
 * Each simulated server hides the classes that the newer servers provide; the selection walks the registered
 * providers in order and picks the first one whose compatibility check passes.
 */
class SpigotAdapterSelectionTest {

    private static final String SERVICE = "fr.xephi.authme.platform.PlatformAdapter";

    // Spigot 1.8.8 - 1.15: no 1.16 Hoglin, no 1.20 sign event, no Paper or Folia classes
    private static final List<String> SPIGOT_1_8 = List.of(
        "io.papermc.", "com.destroystokyo.",
        "org.bukkit.entity.Hoglin",
        "org.bukkit.event.player.PlayerSignOpenEvent");

    // Spigot 1.16 - 1.19: has Hoglin, but no 1.20 sign event and no Paper or Folia classes
    private static final List<String> SPIGOT_1_16 = List.of(
        "io.papermc.", "com.destroystokyo.",
        "org.bukkit.event.player.PlayerSignOpenEvent");

    // Paper 1.21.11+: the Folia region classes are missing (the Folia positive case needs a real Folia server)
    private static final List<String> PAPER_1_21 = List.of("io.papermc.paper.threadedregions.");

    @Test
    void shouldSelectSpigot18OnSpigot18() throws Exception {
        assertThat(selectAdapter(SPIGOT_1_8), equalTo("spigot-1.8"));
    }

    @Test
    void shouldSelectLegacyAdapterOnSpigot116() throws Exception {
        assertThat(selectAdapter(SPIGOT_1_16), equalTo("spigot-legacy"));
    }

    @Test
    void shouldSelectPaperAdapterOnPaper121() throws Exception {
        assertThat(selectAdapter(PAPER_1_21), equalTo("paper-1.21"));
    }

    @Test
    void shouldKeepSpigotFallbackLastInServiceFile() throws Exception {
        List<String> names = new ArrayList<>();
        for (PlatformAdapter adapter : ServiceLoader.load(PlatformAdapter.class)) {
            names.add(adapter.getPlatformName());
        }
        assertThat(names, contains("folia-1.21", "paper-1.21", "spigot-1.21", "spigot-legacy", "spigot-1.8"));
    }

    @Test
    void shouldReportNoCompatibilityErrorForSpigot18OnItsOwnServer() throws Exception {
        SimulatedServerClassLoader loader = new SimulatedServerClassLoader(SPIGOT_1_8);
        Object adapter = newAdapter(loader, "fr.xephi.authme.platform.SpigotPlatformAdapter");
        assertThat(invoke(adapter, "getCompatibilityError"), nullValue());
    }

    /**
     * Mirrors the selection loop of {@code AuthMe.loadPlatformAdapter()}: skip providers that fail to load
     * (LinkageError, ServiceConfigurationError), return the first with no compatibility error.
     */
    private static String selectAdapter(List<String> hiddenPrefixes) throws Exception {
        SimulatedServerClassLoader loader = new SimulatedServerClassLoader(hiddenPrefixes);
        Class<?> service = loader.loadClass(SERVICE);
        @SuppressWarnings("unchecked")
        ServiceLoader<Object> providers = ServiceLoader.load((Class<Object>) service, loader);
        java.util.Iterator<Object> iterator = providers.iterator();
        String firstCompatible = null;
        while (firstCompatible == null) {
            Object adapter;
            try {
                if (!iterator.hasNext()) {
                    break;
                }
                adapter = iterator.next();
            } catch (ServiceConfigurationError | LinkageError e) {
                continue;
            }
            if (invoke(adapter, "getCompatibilityError") == null) {
                firstCompatible = (String) invoke(adapter, "getPlatformName");
            }
        }
        return firstCompatible;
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
