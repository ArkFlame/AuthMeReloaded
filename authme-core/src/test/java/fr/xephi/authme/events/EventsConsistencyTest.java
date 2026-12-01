package fr.xephi.authme.events;

import fr.xephi.authme.ClassCollector;
import fr.xephi.authme.TestHelper;
import org.bukkit.event.Event;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Checks the consistency of the AuthMe event classes.
 */
class EventsConsistencyTest {

    private static final String EVENTS_FOLDER = TestHelper.PROJECT_ROOT + "events/";
    private static List<Class<? extends Event>> classes;

    @BeforeAll
    static void scanEventClasses() {
        ClassCollector classCollector = new ClassCollector(TestHelper.SOURCES_FOLDER, EVENTS_FOLDER);
        classes = classCollector.collectClasses(Event.class);

        if (classes.isEmpty()) {
            throw new IllegalStateException("Did not find any AuthMe event classes. Is the folder correct?");
        }
    }

    @Test
    void shouldExtendFromCustomEvent() {
        for (Class<?> clazz : classes) {
            assertThat("Class " + clazz.getSimpleName() + " is subtype of CustomEvent",
                CustomEvent.class.isAssignableFrom(clazz), equalTo(true));
        }
    }

    /**
     * Bukkit requires a static getHandlerList() method on all event classes, see {@link Event}.
     * This test checks that such a method is present, and that it is <i>absent</i> if the class
     * is not instantiable (abstract class).
     */
    @Test
    void shouldHaveStaticEventHandlerMethod() throws NoSuchMethodException {
        for (Class<?> clazz : classes) {
            boolean instantiable = !clazz.isInterface() && !clazz.isEnum() && !Modifier.isAbstract(clazz.getModifiers());
            if (instantiable) {
                Method handlerListMethod = clazz.getMethod("getHandlerList");
                assertThat("Class " + clazz.getSimpleName() + " has static method getHandlerList()",
                    Modifier.isStatic(handlerListMethod.getModifiers()), equalTo(true));
            } else {
                assertThrows(NoSuchMethodException.class, () -> clazz.getMethod("getHandlerList"),
                    "Non-instantiable class " + clazz.getSimpleName() + " must not have getHandlerList()");
            }
        }
    }
}
