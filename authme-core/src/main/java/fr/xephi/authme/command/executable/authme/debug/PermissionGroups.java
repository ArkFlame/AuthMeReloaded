package fr.xephi.authme.command.executable.authme.debug;

import fr.xephi.authme.command.CommandUtils;
import fr.xephi.authme.data.limbo.UserGroup;
import fr.xephi.authme.permission.DebugSectionPermissions;
import fr.xephi.authme.permission.PermissionNode;
import fr.xephi.authme.permission.PermissionsManager;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.List;

import static java.util.stream.Collectors.joining;

/**
 * Outputs the permission groups of a player.
 */
class PermissionGroups implements DebugSection {

    @Inject
    private PermissionsManager permissionsManager;

    @Override
    public String getName() {
        return "groups";
    }

    @Override
    public String getDescription() {
        return "Show permission groups a player belongs to";
    }

    @Override
    public void execute(CommandSender sender, List<String> arguments) {
        sendTitle(sender, "permission groups");
        String name = CommandUtils.getTargetPlayerName(sender, arguments);
        if (name == null) {
            sender.sendMessage("Usage: /authme debug groups <player>");
            return;
        }
        Player player = Bukkit.getPlayer(name);
        if (player == null) {
            sender.sendMessage("Player " + name + " could not be found");
            return;
        }
        sender.sendMessage("Player " + name + " has permission groups: "
            + permissionsManager.getGroups(player).stream()
                .map(UserGroup::getGroupName)
                .collect(joining(", ")));
        UserGroup primaryGroup = permissionsManager.hasGroupSupport()
            ? permissionsManager.getPrimaryGroup(player) : null;
        sender.sendMessage("Primary group is: " + (primaryGroup == null ? "N/A" : primaryGroup.getGroupName()));
    }

    @Override
    public PermissionNode getRequiredPermission() {
        return DebugSectionPermissions.PERM_GROUPS;
    }
}
