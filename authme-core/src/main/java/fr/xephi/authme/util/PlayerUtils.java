package fr.xephi.authme.util;

import org.bukkit.entity.Player;

import java.net.InetSocketAddress;

/**
 * Player utilities.
 */
public final class PlayerUtils {

    // Utility class
    private PlayerUtils() {
    }

    /** Returns the IP of the given player. */
    public static String getPlayerIp(Player player) {
        return player.getAddress().getAddress().getHostAddress();
    }

    /** Returns whether the player is connected from the given IP; false if either address is missing. */
    public static boolean hasIp(Player player, String ip) {
        if (ip == null) {
            return false;
        }
        InetSocketAddress address = player.getAddress();
        return address != null && address.getAddress() != null
            && address.getAddress().getHostAddress().equalsIgnoreCase(ip);
    }

    /** Returns if the player is an NPC or not. */
    public static boolean isNpc(Player player) {
        return player.hasMetadata("NPC");
    }

}
