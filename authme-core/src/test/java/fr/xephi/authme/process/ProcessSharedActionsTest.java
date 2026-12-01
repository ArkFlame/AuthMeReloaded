package fr.xephi.authme.process;

import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test for {@link ProcessSharedActions}.
 */
class ProcessSharedActionsTest {

    @Test
    void shouldOwnQuitOnceAndReleaseTheMarker() {
        String name = "QuitOwner-" + UUID.randomUUID();

        assertTrue(ProcessSharedActions.beginQuit(name));
        assertTrue(ProcessSharedActions.isQuitting(name.toUpperCase(Locale.ROOT)));
        assertFalse(ProcessSharedActions.beginQuit(name.toLowerCase(Locale.ROOT)));

        ProcessSharedActions.endQuit(name.toUpperCase(Locale.ROOT));

        assertFalse(ProcessSharedActions.isQuitting(name));
        assertTrue(ProcessSharedActions.beginQuit(name));
        ProcessSharedActions.endQuit(name);
    }
}
