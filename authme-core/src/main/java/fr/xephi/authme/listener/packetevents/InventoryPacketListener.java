package fr.xephi.authme.listener.packetevents;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;

public class InventoryPacketListener extends PacketListenerAbstract {

    private static final int PLAYER_INVENTORY = 0;
    // Crafting (5) + Armor (4) + Main inventory (27) + Hotbar (9)
    private static final int INVENTORY_SIZE = 45;
    // Built on first use: ItemStack.EMPTY needs the PacketEvents API to be initialized. Instance
    // state so that the list and its ItemStack references are released when the listener is disabled.
    private volatile List<ItemStack> blankItems;

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(InventoryPacketListener.class);
    private final PlayerCache playerCache;
    private final DataSource dataSource;

    public InventoryPacketListener(PlayerCache playerCache, DataSource dataSource) {
        this.playerCache = playerCache;
        this.dataSource = dataSource;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        // Another plugin may have cancelled this packet already: skip wrapper creation and lookups.
        if (event.isCancelled()) {
            return;
        }
        // No player (shutdown/reload) means there is nobody to hide the inventory from: skip
        // wrapper construction (reflection) and the cache/DB lookups below.
        if (event.getPlayer() == null) {
            return;
        }
        PacketTypeCommon packetType = event.getPacketType();
        if (packetType != PacketType.Play.Server.WINDOW_ITEMS && packetType != PacketType.Play.Server.SET_SLOT) {
            return;
        }
        int windowId = packetType == PacketType.Play.Server.WINDOW_ITEMS
            ? new WrapperPlayServerWindowItems(event).getWindowId()
            : new WrapperPlayServerSetSlot(event).getWindowId();
        if (windowId == PLAYER_INVENTORY) {
            cancelIfShouldHide(event);
        }
    }

    private void cancelIfShouldHide(PacketSendEvent event) {
        Player player = event.getPlayer();
        String name = player == null ? null : player.getName();
        if (name != null && !playerCache.isAuthenticated(name) && dataSource.isAuthAvailable(name)) {
            event.setCancelled(true);
        }
    }

    public void sendBlankInventoryPacket(Player player) {
        if (player == null) {
            return;
        }
        try {
            List<ItemStack> items = blankItems;
            if (items == null) {
                items = Collections.nCopies(INVENTORY_SIZE, ItemStack.EMPTY);
                blankItems = items;
            }
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, new WrapperPlayServerWindowItems(
                PLAYER_INVENTORY, 0, items, ItemStack.EMPTY));
        } catch (Exception e) {
            logger.logException("Error during sending blank inventory", e);
        }
    }
}
