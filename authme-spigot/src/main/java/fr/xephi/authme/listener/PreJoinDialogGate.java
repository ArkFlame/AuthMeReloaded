package fr.xephi.authme.listener;

import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.service.PendingPremiumCache;
import com.destroystokyo.paper.profile.PlayerProfile;
import fr.xephi.authme.service.SessionService;
import io.papermc.paper.connection.PlayerConfigurationConnection;

import java.net.InetSocketAddress;
import java.util.UUID;

/**
 * Decides whether a connection still needs a blocking pre-join dialog.
 */
final class PreJoinDialogGate {

    // MC 1.21.6 (protocol 771) introduced the dialog / custom-click packets required for pre-join dialogs
    private static final int DIALOG_MIN_PROTOCOL = 771;

    private PreJoinDialogGate() {
    }

    static boolean shouldSkipDialogs(String normalizedName, PlayerConfigurationConnection connection,
                                     PlayerCache playerCache, ProxySessionManager proxySessionManager,
                                     SessionService sessionService, DataSource dataSource,
                                     PendingPremiumCache pendingPremiumCache) {
        if (playerCache.isAuthenticated(normalizedName)) {
            return true;
        }

        // A client that cannot render dialogs is skipped before any DB-backed check.
        if (connection == null || !isClientDialogCapable(connection)) {
            return true;
        }

        if (hasValidProxySession(normalizedName, proxySessionManager, dataSource, pendingPremiumCache)) {
            return true;
        }

        InetSocketAddress clientAddress = connection.getClientAddress();
        String ipAddress = clientAddress == null || clientAddress.getAddress() == null
            ? null : clientAddress.getAddress().getHostAddress();
        return sessionService.hasValidSession(normalizedName, ipAddress);
    }

    /** True when a queued proxy login exists and either needs no verification or was verified for this name. */
    static boolean hasValidProxySession(String normalizedName, ProxySessionManager proxySessionManager,
                                        DataSource dataSource, PendingPremiumCache pendingPremiumCache) {
        if (!proxySessionManager.shouldResumeSession(normalizedName)) {
            return false;
        }
        ProxySessionManager.ProxyLoginRequest request = proxySessionManager.getLoginRequest(normalizedName);
        return request != null && isProxyPremiumRequestValid(normalizedName, request, dataSource, pendingPremiumCache);
    }

    static boolean isProxyPremiumRequestValid(String normalizedName, ProxySessionManager.ProxyLoginRequest request,
                                              DataSource dataSource, PendingPremiumCache pendingPremiumCache) {
        UUID verifiedUuid = request.verifiedPremiumUuid();
        if (verifiedUuid == null) {
            return true;
        }
        PlayerAuth auth = dataSource.getAuth(normalizedName);
        if (auth == null) {
            return false;
        }
        UUID expectedUuid = auth.isPremium()
            ? auth.getPremiumUuid()
            : pendingPremiumCache.getPendingUuid(normalizedName);
        return verifiedUuid.equals(expectedUuid);
    }

    private static boolean isClientDialogCapable(PlayerConfigurationConnection connection) {
        PlayerProfile profile = connection.getProfile();
        UUID playerId = profile == null ? null : profile.getId();
        // An unknown protocol stays capable: the player must still be offered the normal dialog.
        if (playerId == null) {
            return true;
        }
        int protocol = ViaVersionSupport.getProtocolVersion(playerId);
        return protocol < 0 || protocol >= DIALOG_MIN_PROTOCOL;
    }
}
