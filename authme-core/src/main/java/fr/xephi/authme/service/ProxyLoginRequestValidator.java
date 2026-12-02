package fr.xephi.authme.service;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.service.bungeecord.BungeeSender;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PremiumSettings;
import org.bukkit.entity.Player;

import javax.inject.Inject;
import java.util.Locale;
import java.util.UUID;

/**
 * Validates premium data attached to proxy-initiated auto-login requests.
 *
 * <p>The backend only accepts a proxy-supplied Mojang UUID if it matches either the stored premium
 * UUID for the account or a currently pending premium enrollment being finalized. Any mismatch is
 * treated as an invalid premium claim and the auto-login request is rejected.</p>
 */
public class ProxyLoginRequestValidator {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(ProxyLoginRequestValidator.class);

    @Inject
    private DataSource dataSource;

    @Inject
    private PlayerCache playerCache;

    @Inject
    private PendingPremiumCache pendingPremiumCache;

    @Inject
    private PremiumService premiumService;

    @Inject
    private BungeeSender bungeeSender;

    @Inject
    private Messages messages;

    @Inject
    private Settings settings;

    /**
     * Read-only check of a proxy-verified premium UUID during the configuration phase, when no
     * {@link Player} exists yet. It never consumes the pending entry, sends messages or finalizes
     * premium: the post-join {@link #validate} still does that. Fails closed on any mismatch.
     *
     * @param playerName the proxy-supplied player name
     * @param verifiedPremiumUuid the Mojang UUID verified by the proxy, or null for a regular session resume
     * @return true if the UUID may be queued, false otherwise
     */
    public boolean validateConfigPhase(String playerName, UUID verifiedPremiumUuid) {
        if (verifiedPremiumUuid == null) {
            return true;
        }
        if (playerName == null || verifiedPremiumUuid.version() != 4
            || !settings.getProperty(PremiumSettings.ENABLE_PREMIUM)) {
            return false;
        }
        PlayerAuth auth = playerCache.getAuth(playerName);
        if (auth == null) {
            auth = dataSource.getAuth(playerName.toLowerCase(Locale.ROOT));
            if (auth == null) {
                return false;
            }
        }
        if (auth.isPremium()) {
            return verifiedPremiumUuid.equals(auth.getPremiumUuid());
        }
        return verifiedPremiumUuid.equals(pendingPremiumCache.getPendingUuid(playerName));
    }

    /**
     * Validates an optional premium UUID coming from the proxy and finalizes pending premium
     * enrollment when the UUID was verified by the proxy and matches the pending entry.
     *
     * @param player the player to validate for
     * @param verifiedPremiumUuid the Mojang UUID verified by the proxy, or null for a regular session resume
     * @return true if the proxy login request can proceed, false otherwise
     */
    public boolean validate(Player player, UUID verifiedPremiumUuid) {
        if (verifiedPremiumUuid == null) {
            return true;
        }

        String playerName = player.getName();
        if (playerName == null) {
            logger.warning("Rejected proxy premium login: player has no name");
            return false;
        }
        if (verifiedPremiumUuid.version() != 4) {
            // A Mojang-issued UUID is always v4; anything else was invented by the client or proxy.
            logger.warning("Rejected proxy premium login for " + playerName + ": UUID is not Mojang-issued");
            bungeeSender.sendPremiumUnset(playerName);
            return false;
        }
        if (!settings.getProperty(PremiumSettings.ENABLE_PREMIUM)) {
            // The proxy still holds this name in its premium cache; tell it to drop the entry so the
            // player is not forced through Mojang verification again while the feature is disabled.
            logger.info("Rejected proxy premium login for " + playerName + ": premium is disabled");
            bungeeSender.sendPremiumUnset(playerName);
            return false;
        }

        PlayerAuth auth = playerCache.getAuth(playerName);
        if (auth == null) {
            auth = dataSource.getAuth(playerName.toLowerCase(Locale.ROOT));
            if (auth == null) {
                logger.warning("Rejected proxy premium login for " + playerName + ": no auth record found");
                return false;
            }
        }

        if (auth.isPremium()) {
            if (!verifiedPremiumUuid.equals(auth.getPremiumUuid())) {
                logger.warning("Rejected proxy premium login for " + playerName
                    + ": verified UUID does not match stored premium UUID");
                return false;
            }
            return true;
        }

        UUID pendingPremiumUuid = pendingPremiumCache.removePending(playerName);
        if (pendingPremiumUuid == null) {
            logger.debug("No pending premium entry for " + playerName
                + " — possibly already processed by canBypassWithPremium");
            return false;
        }

        if (!verifiedPremiumUuid.equals(pendingPremiumUuid)) {
            logger.warning("Rejected proxy premium login for " + playerName + ": verified UUID "
                + verifiedPremiumUuid + " does not match pending premium UUID " + pendingPremiumUuid);
            bungeeSender.sendPremiumUnset(playerName);
            messages.send(player, MessageKey.PREMIUM_PENDING_FAIL);
            return false;
        }

        logger.info("Finalizing pending premium for " + playerName + " (verified=" + verifiedPremiumUuid + ")");
        premiumService.finalizePendingPremium(player, verifiedPremiumUuid);
        return true;
    }
}
