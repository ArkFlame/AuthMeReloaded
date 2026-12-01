package fr.xephi.authme.command;

import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.permission.PermissionNode;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.BukkitServiceTestHelper;
import org.bukkit.command.CommandSender;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Shared fixtures for command tests.
 */
public final class CommandTestFixtures {

    private CommandTestFixtures() {
    }

    /** Creates a mock command sender. */
    public static CommandSender mockSender() {
        return mock(CommandSender.class);
    }

    /** Creates a mock command sender with the given name. */
    public static CommandSender mockSenderWithName(String name) {
        CommandSender sender = mockSender();
        given(sender.getName()).willReturn(name);
        return sender;
    }

    /** Stubs a permission check for the given sender. */
    public static void stubPermission(PermissionsManager permissionsManager, CommandSender sender,
                                      PermissionNode permission, boolean allowed) {
        given(permissionsManager.hasPermission(sender, permission)).willReturn(allowed);
    }

    /** Stubs an offline permission check for the given player name. */
    public static void stubOfflinePermission(PermissionsManager permissionsManager, String playerName,
                                             PermissionNode permission, boolean allowed) {
        given(permissionsManager.hasPermissionOffline(playerName, permission)).willReturn(allowed);
    }

    /** Makes BukkitService run supplied tasks immediately so assertions stay deterministic. */
    public static void runTasksImmediately(BukkitService bukkitService) {
        BukkitServiceTestHelper.setBukkitServiceToRunTaskOptionallyAsync(bukkitService);
    }

    /** Asserts that the command declares the expected message for an argument mismatch. */
    public static void assertArgumentsMismatchMessage(ExecutableCommand command, MessageKey expected) {
        assertThat(command.getArgumentsMismatchMessage(), equalTo(expected));
    }
}
