package fr.xephi.authme.events;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.net.InetAddress;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** Shared mocks for the event tests, so each fixture sets up only what its event reads. */
final class EventTestFixtures {

    private EventTestFixtures() {
    }

    static Player player() {
        return mock(Player.class);
    }

    static Location location() {
        return mock(Location.class);
    }

    static InetAddress inetAddress() {
        return mock(InetAddress.class);
    }

    static ItemStack itemStack() {
        return mock(ItemStack.class);
    }

    static Player playerAt(Location origin) {
        Player player = player();
        given(player.getLocation()).willReturn(origin);
        return player;
    }

    static Player playerWithInventory(ItemStack[] contents, ItemStack[] armor) {
        Player player = player();
        PlayerInventory inventory = mock(PlayerInventory.class);
        given(player.getInventory()).willReturn(inventory);
        given(inventory.getContents()).willReturn(contents);
        given(inventory.getArmorContents()).willReturn(armor);
        return player;
    }
}
