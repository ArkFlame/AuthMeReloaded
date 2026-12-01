package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.command.CommandUtils;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.BukkitService;
import org.bukkit.command.CommandSender;

import javax.inject.Inject;
import java.util.List;

/**
 * Removes the stored last position of a user or of all.
 */
public class PurgeLastPositionCommand extends AbstractPlayerAuthCommand {

    @Inject
    private BukkitService bukkitService;

    @Inject
    private PlayerCache playerCache;

    @Override
    public void executeCommand(CommandSender sender, List<String> arguments) {
        String playerName = CommandUtils.getTargetPlayerName(sender, arguments);
        if (playerName == null) {
            getCommonService().send(sender, MessageKey.COMMAND_INCORRECT_ARGUMENTS);
            return;
        }

        if ("*".equals(playerName)) {
            // One database write per account: keep the whole table walk off the server thread
            bukkitService.runTaskOptionallyAsync(() -> {
                for (PlayerAuth auth : getDataSource().getAllAuths()) {
                    resetAndSaveLastPosition(auth);
                }
                sender.sendMessage("All players last position locations are now reset");
            });
        } else {
            bukkitService.runTaskOptionallyAsync(() -> {
                PlayerAuth auth = getAuthOrReportUnknown(sender, playerName);
                if (auth == null) {
                    return;
                }

                resetAndSaveLastPosition(auth);
                sender.sendMessage(playerName + "'s last position location is now reset");
            });
        }
    }

    private void resetAndSaveLastPosition(PlayerAuth auth) {
        // Persist through a detached copy so a failed write leaves the cached auth untouched
        PlayerAuth reset = PlayerAuth.builder()
            .name(auth.getNickname())
            .locX(0d).locY(0d).locZ(0d).locWorld("world")
            .build();
        if (!getDataSource().updateQuitLoc(reset)) {
            return;
        }
        auth.setQuitLocX(0d);
        auth.setQuitLocY(0d);
        auth.setQuitLocZ(0d);
        auth.setWorld("world");
        playerCache.updatePlayerIfPresent(auth);
    }
}
