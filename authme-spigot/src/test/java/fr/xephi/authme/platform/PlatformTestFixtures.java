package fr.xephi.authme.platform;

import fr.xephi.authme.listener.BlockListener;
import fr.xephi.authme.listener.DoubleLoginFixListener;
import fr.xephi.authme.listener.EntityAirChangeListener;
import fr.xephi.authme.listener.EntityListener;
import fr.xephi.authme.listener.EntityPickupItemListener;
import fr.xephi.authme.listener.LoginLocationFixListener;
import fr.xephi.authme.listener.PlayerListener;
import fr.xephi.authme.listener.PlayerSwapHandItemsListener;
import fr.xephi.authme.listener.ServerListener;
import org.bukkit.event.Listener;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Shared expected-listener list for the three platform adapter tests. */
final class PlatformTestFixtures {
    private static final List<Class<? extends Listener>> CORE_LISTENERS = List.of(
        PlayerListener.class,
        BlockListener.class,
        EntityListener.class,
        ServerListener.class,
        DoubleLoginFixListener.class,
        LoginLocationFixListener.class,
        PlayerSwapHandItemsListener.class,
        EntityAirChangeListener.class,
        EntityPickupItemListener.class);

    private PlatformTestFixtures() {
    }

    static Class<?>[] expectedListeners(Class<? extends Listener>... platformSpecific) {
        List<Class<? extends Listener>> expected = new ArrayList<>(CORE_LISTENERS);
        expected.addAll(Arrays.asList(platformSpecific));
        return expected.toArray(new Class<?>[0]);
    }

    /** Dialog spec used by both 1.21 platform adapter tests. */
    static DialogWindowSpec dialog() {
        return new DialogWindowSpec("Title", List.of(new DialogInputSpec("password", "Password", 100)),
            "Submit", "Cancel", false, false, null);
    }
}
