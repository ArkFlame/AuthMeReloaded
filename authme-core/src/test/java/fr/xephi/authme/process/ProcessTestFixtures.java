package fr.xephi.authme.process;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import org.bukkit.entity.Player;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.both;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.mockito.BDDMockito.given;

/**
 * Shared player and auth fixtures for process tests.
 */
public final class ProcessTestFixtures {

    private ProcessTestFixtures() {
    }

    /** Creates a player mock with the given name and socket address. */
    public static Player mockPlayer(String name, String ip) {
        Player player = mockPlayerWithName(name);
        TestHelper.mockIpAddressToPlayer(player, ip);
        return player;
    }

    /** Creates an online player mock with the given name and socket address. */
    public static Player mockOnlinePlayer(String name, String ip) {
        Player player = mockPlayer(name, ip);
        given(player.isOnline()).willReturn(true);
        return player;
    }

    /** Asserts that the registration date was set within the measured bounds of the call under test. */
    public static void assertRegistrationDateWithin(PlayerAuth auth, long before, long after) {
        assertThat("Registration date should fall within the call bounds", auth.getRegistrationDate(),
            both(greaterThanOrEqualTo(before)).and(lessThanOrEqualTo(after)));
    }
}
