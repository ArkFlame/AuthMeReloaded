package fr.xephi.authme.listener.packetevents;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.Mockito.mock;

/**
 * Tests that the blank inventory state is scoped to a single listener instance.
 */
class InventoryPacketListenerTest {

    @Test
    void blankItemsFieldShouldNotBeStatic() throws NoSuchFieldException {
        Field field = InventoryPacketListener.class.getDeclaredField("blankItems");

        assertThat("blankItems must live on the listener so it is released on disable",
            Modifier.isStatic(field.getModifiers()), equalTo(false));
    }

    @Test
    void shouldNotShareBlankItemsBetweenListenerInstances() {
        InventoryPacketListener first = newListener();
        InventoryPacketListener second = newListener();
        List<?> preset = Collections.emptyList();
        ReflectionTestUtils.setField(first, "blankItems", preset);

        assertThat(ReflectionTestUtils.getFieldValue(InventoryPacketListener.class, first, "blankItems"),
            sameInstance(preset));
        assertThat(ReflectionTestUtils.getFieldValue(InventoryPacketListener.class, second, "blankItems"),
            nullValue());
    }

    private static InventoryPacketListener newListener() {
        return new InventoryPacketListener(mock(PlayerCache.class), mock(DataSource.class));
    }
}
