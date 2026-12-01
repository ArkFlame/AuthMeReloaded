package fr.xephi.authme.process.register.executors;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.security.crypts.HashedPassword;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import static fr.xephi.authme.AuthMeMatchers.equalToHash;
import static fr.xephi.authme.AuthMeMatchers.hasAuthBasicData;
import static fr.xephi.authme.process.ProcessTestFixtures.assertRegistrationDateWithin;
import static fr.xephi.authme.process.ProcessTestFixtures.mockPlayer;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link PlayerAuthBuilderHelper}.
 */
class PlayerAuthBuilderHelperTest {

    @Test
    void shouldConstructPlayerAuth() {
        Player player = mockPlayer("Noah", "192.168.34.47");
        HashedPassword hashedPassword = new HashedPassword("myHash0001");
        String email = "test@example.org";

        long before = System.currentTimeMillis();
        PlayerAuth auth = PlayerAuthBuilderHelper.createPlayerAuth(
            PasswordRegisterParams.of(player, "password", email), hashedPassword, email);
        long after = System.currentTimeMillis();

        assertThat(auth, hasAuthBasicData("noah", "Noah", email, null));
        assertThat(auth.getRegistrationIp(), equalTo("192.168.34.47"));
        assertRegistrationDateWithin(auth, before, after);
        assertThat(auth.getPassword(), equalToHash("myHash0001"));
    }
}
