package fr.xephi.authme.data;

import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.permission.PlayerPermission;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.ProtectionSettings;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Locale;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.BDDMockito.given;

/**
 * Test for {@link QuickCommandsProtectionManager}.
 */
@ExtendWith(MockitoExtension.class)
class QuickCommandsProtectionManagerTest {

    @Mock
    private Settings settings;

    @Mock
    private PermissionsManager permissionsManager;

    @Test
    void shouldAllowCommand() {
        // given
        String playername = "PlayerName";
        Player player = mockPlayerWithName(playername);
        given(settings.getProperty(ProtectionSettings.QUICK_COMMANDS_DENIED_BEFORE_MILLISECONDS)).willReturn(0);
        given(permissionsManager.hasPermission(player, PlayerPermission.QUICK_COMMANDS_PROTECTION)).willReturn(true);

        String name = "TestName";

        QuickCommandsProtectionManager qcpm = new QuickCommandsProtectionManager(settings, permissionsManager);
        qcpm.processJoin(player);

        // when
        boolean test1 = qcpm.isAllowed(name);
        boolean test2 = qcpm.isAllowed(playername);

        // then
        assertThat(test1, equalTo(true));
        assertThat(test2, equalTo(true));
    }

    @Test
    void shouldDenyCommand() {
        // given
        String name = "TestName1";
        Player player = mockPlayerWithName(name);
        given(settings.getProperty(ProtectionSettings.QUICK_COMMANDS_DENIED_BEFORE_MILLISECONDS)).willReturn(5000);

        QuickCommandsProtectionManager qcpm = new QuickCommandsProtectionManager(settings, permissionsManager);
        given(permissionsManager.hasPermission(player, PlayerPermission.QUICK_COMMANDS_PROTECTION)).willReturn(true);
        qcpm.processJoin(player);

        // when
        boolean test = qcpm.isAllowed(name);

        // then
        assertThat(test, equalTo(false));
    }

    @Test
    void shouldDenyCommandRegardlessOfNameCase() {
        // given
        String name = "TestName2";
        Player player = mockPlayerWithName(name);
        given(settings.getProperty(ProtectionSettings.QUICK_COMMANDS_DENIED_BEFORE_MILLISECONDS)).willReturn(5000);
        given(permissionsManager.hasPermission(player, PlayerPermission.QUICK_COMMANDS_PROTECTION)).willReturn(true);
        QuickCommandsProtectionManager qcpm = new QuickCommandsProtectionManager(settings, permissionsManager);
        qcpm.processJoin(player);

        // when / then
        assertThat(qcpm.isAllowed(name.toLowerCase(Locale.ROOT)), equalTo(false));
        assertThat(qcpm.isAllowed(name.toUpperCase(Locale.ROOT)), equalTo(false));
    }
}
