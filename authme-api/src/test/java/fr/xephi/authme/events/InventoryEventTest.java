package fr.xephi.authme.events;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.sameInstance;

/** Focused checks for inventory protection and restoration events. */
class InventoryEventTest {

    private final ItemStack[] contents = { EventTestFixtures.itemStack() };
    private final ItemStack[] armor = { EventTestFixtures.itemStack() };

    @Test
    void protectEventSnapshotsInventoryAndArmor() {
        Player player = EventTestFixtures.playerWithInventory(contents, armor);
        ProtectInventoryEvent event = new ProtectInventoryEvent(player, true);

        assertThat(event.getPlayer(), sameInstance(player));
        assertThat(event.getStoredInventory(), sameInstance(contents));
        assertThat(event.getStoredArmor(), sameInstance(armor));
        assertThat(event.isAsynchronous(), equalTo(true));
        assertThat(event.isCancelled(), equalTo(false));
    }

    @Test
    void snapshotsAreReturnedAsIsOnEveryRead() {
        ProtectInventoryEvent event = new ProtectInventoryEvent(EventTestFixtures.playerWithInventory(contents, armor), false);

        assertThat(event.getStoredInventory(), sameInstance(contents));
        assertThat(event.getStoredInventory(), sameInstance(contents));
        assertThat(event.getStoredArmor(), sameInstance(armor));
        assertThat(event.getStoredArmor(), sameInstance(armor));
    }

    @Test
    void restoreEventIsSynchronousAndCancellable() {
        Player player = EventTestFixtures.player();
        RestoreInventoryEvent event = new RestoreInventoryEvent(player);

        assertThat(event.getPlayer(), sameInstance(player));
        assertThat(event.isAsynchronous(), equalTo(false));

        event.setCancelled(true);
        assertThat(event.isCancelled(), equalTo(true));
    }
}
