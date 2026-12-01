package fr.xephi.authme.process.register.executors;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.util.PlayerUtils;

import java.util.Locale;

/**
 * Helper for constructing PlayerAuth objects.
 */
final class PlayerAuthBuilderHelper {

    private PlayerAuthBuilderHelper() {
    }

    /**
     * Creates a {@link PlayerAuth} object with the given data. The player name is taken from the
     * parameters snapshot so the Bukkit lookup happens only once per registration.
     */
    static PlayerAuth createPlayerAuth(RegistrationParameters params, HashedPassword hashedPassword, String email) {
        String playerName = params.getPlayerName();
        return PlayerAuth.builder()
            .name(playerName.toLowerCase(Locale.ROOT))
            .realName(playerName)
            .password(hashedPassword)
            .email(email)
            .registrationIp(PlayerUtils.getPlayerIp(params.getPlayer()))
            .registrationDate(System.currentTimeMillis())
            .uuid(params.getPlayer().getUniqueId())
            .build();
    }
}
