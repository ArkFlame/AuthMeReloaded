package fr.xephi.authme.listener;

import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.TeleportUtils;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import javax.inject.Inject;

/**
 * Moves players who log in inside a portal or underground to a safe location.
 *
 * <p>Ported from HaHaWTH/AuthMeReReloaded. Both fixes are opt-in and disabled by default.</p>
 */
public class LoginLocationFixListener implements Listener {

    private static final String[] PORTAL_MATERIAL_NAMES = {"PORTAL", "PORTAL_BLOCK", "NETHER_PORTAL"};
    private static final Material PORTAL_MATERIAL = resolvePortalMaterial();
    private static final boolean MIN_HEIGHT_AVAILABLE = hasMinHeight();
    private static final BlockFace[] NEIGHBOR_FACES = {
        BlockFace.WEST, BlockFace.EAST, BlockFace.NORTH, BlockFace.SOUTH,
        BlockFace.SOUTH_EAST, BlockFace.SOUTH_WEST, BlockFace.NORTH_EAST, BlockFace.NORTH_WEST
    };
    // Bound the join-time scan: 128 block lookups cover a deep cave to the surface in normal worlds.
    private static final int MAX_UNDERGROUND_PROBES = 128;

    @Inject
    private CommonService commonService;

    @EventHandler
    public void onLoginLocationFix(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Location joinLocation = player.getLocation();

        boolean fixPortal = commonService.getProperty(SecuritySettings.LOGIN_LOC_FIX_SUB_PORTAL);
        boolean fixUnderground = commonService.getProperty(SecuritySettings.LOGIN_LOC_FIX_SUB_UNDERGROUND);
        // A portal escape already teleported the player; the underground fix would act on the stale join location.
        if (fixPortal && fixPortalStuck(player, joinLocation)) {
            return;
        }
        if (fixUnderground) {
            fixUndergroundStuck(player, joinLocation);
        }
    }

    private boolean fixPortalStuck(Player player, Location joinLocation) {
        if (PORTAL_MATERIAL == null) {
            return false;
        }
        Block joinBlock = joinLocation.getBlock();
        Block above = joinBlock.getRelative(BlockFace.UP);
        if (joinBlock.getType() != PORTAL_MATERIAL && above.getType() != PORTAL_MATERIAL) {
            return false;
        }

        for (BlockFace face : NEIGHBOR_FACES) {
            Block adjacent = joinBlock.getRelative(face);
            if (isFreeSpot(adjacent)) {
                teleportAndNotify(player, adjacent, 0.1, MessageKey.LOCATION_FIX_PORTAL);
                return true;
            }
        }

        // No free spot nearby: break the portal blocks so the player is not trapped.
        above.breakNaturally();
        joinBlock.breakNaturally();
        commonService.send(player, MessageKey.LOCATION_FIX_PORTAL);
        return false;
    }

    private void fixUndergroundStuck(Player player, Location joinLocation) {
        Material aboveType = joinLocation.getBlock().getRelative(BlockFace.UP).getType();
        if (!aboveType.isOccluding() && aboveType != Material.LAVA) {
            return;
        }

        World world = player.getWorld();
        int minHeight = MIN_HEIGHT_AVAILABLE ? world.getMinHeight() : 0;
        int maxHeight = world.getMaxHeight();
        int x = joinLocation.getBlockX();
        int z = joinLocation.getBlockZ();
        int originalY = Math.max(minHeight, Math.min(maxHeight, joinLocation.getBlockY()));
        // Scan outward from the join Y instead of the whole column: most players are a few blocks
        // below the surface, and each getBlockAt may synchronously load a chunk.
        int probes = 0;
        for (int y = originalY; y <= maxHeight && probes < MAX_UNDERGROUND_PROBES; y++, probes++) {
            if (fixSpotIfFree(player, world, x, y, z)) {
                return;
            }
        }
        for (int y = originalY - 1; y >= minHeight && probes < MAX_UNDERGROUND_PROBES; y--, probes++) {
            if (fixSpotIfFree(player, world, x, y, z)) {
                return;
            }
        }
        // No free spot found: keep the original Y so the player is not sent above the build limit.
        teleportAndNotify(player, world.getBlockAt(x, originalY, z), 1.1, MessageKey.LOCATION_FIX_UNDERGROUND_CANT_FIX);
    }

    private boolean fixSpotIfFree(Player player, World world, int x, int y, int z) {
        Block block = world.getBlockAt(x, y, z);
        Material belowType = block.getRelative(BlockFace.DOWN).getType();
        if (belowType.isBlock() && isFreeSpot(block)) {
            if (belowType == Material.LAVA) {
                block.getRelative(BlockFace.DOWN).setType(Material.DIRT);
            }
            teleportAndNotify(player, block, 0.1, MessageKey.LOCATION_FIX_UNDERGROUND);
            return true;
        }
        return false;
    }

    private static boolean isFreeSpot(Block block) {
        return block.getType() == Material.AIR && block.getRelative(BlockFace.UP).getType() == Material.AIR;
    }

    private void teleportAndNotify(Player player, Block block, double yOffset, MessageKey message) {
        TeleportUtils.teleport(player, block.getLocation().add(0.5, yOffset, 0.5));
        commonService.send(player, message);
    }

    private static Material resolvePortalMaterial() {
        for (String name : PORTAL_MATERIAL_NAMES) {
            Material material = Material.matchMaterial(name);
            if (material != null) {
                return material;
            }
        }
        return null;
    }

    private static boolean hasMinHeight() {
        try {
            World.class.getMethod("getMinHeight");
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }
}
