package fr.xephi.authme.process;

import fr.xephi.authme.permission.PlayerStatePermission;
import fr.xephi.authme.proxy.ProxyMessageType;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import fr.xephi.authme.service.bungeecord.BungeeSender;
import fr.xephi.authme.util.InternetProtocolUtils;
import org.bukkit.entity.Player;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Small actions shared by the login, register, join and logout processes. */
public final class ProcessSharedActions {
    /** Lowercase names of players whose quit is being processed, to keep login and quit from racing. */
    private static final ConcurrentMap<String, Boolean> QUITTING = new ConcurrentHashMap<>();

    private ProcessSharedActions() {
    }

    /**
     * Marks the start of a quit. Only the first quit for a name owns the cleanup; concurrent
     * duplicate quit events must not repeat the database updates.
     *
     * @param name the player's name
     * @return true if this call marked the quit, false if a quit is already in progress
     */
    public static boolean beginQuit(String name) {
        return beginQuitNormalized(name.toLowerCase(Locale.ROOT));
    }

    /** Variant of {@link #beginQuit(String)} for a name already lowercased with {@link Locale#ROOT}. */
    public static boolean beginQuitNormalized(String normalizedName) {
        return QUITTING.putIfAbsent(normalizedName, Boolean.TRUE) == null;
    }

    /** Clears the quit marker; call from a finally block so a failed cleanup cannot leave a stale marker. */
    public static void endQuit(String name) {
        endQuitNormalized(name.toLowerCase(Locale.ROOT));
    }

    /** Variant of {@link #endQuit(String)} for a name already lowercased with {@link Locale#ROOT}. */
    public static void endQuitNormalized(String normalizedName) {
        QUITTING.remove(normalizedName);
    }

    /** True while the named player's quit is still being processed. */
    public static boolean isQuitting(String name) {
        return isQuittingNormalized(name.toLowerCase(Locale.ROOT));
    }

    /** Variant of {@link #isQuitting(String)} for a name already lowercased with {@link Locale#ROOT}. */
    public static boolean isQuittingNormalized(String normalizedName) {
        return QUITTING.containsKey(normalizedName);
    }

    /** Drops markers left behind by a quit interrupted by reload or disable. */
    public static void clearQuitting() {
        QUITTING.clear();
    }

    /** Sends the BungeeCord login notification once the player is eligible for plugin messages. */
    public static void sendLoginMessageToProxy(BukkitService bukkitService, BungeeSender bungeeSender, Player player) {
        if (bungeeSender.isEnabled()) {
            // "You can't send plugin messages directly after a player joins" -- see
            // https://www.spigotmc.org/wiki/bukkit-bungee-plugin-messaging-channel/
            bukkitService.scheduleSyncDelayedTask(player, () ->
                bungeeSender.sendAuthMeBungeecordMessage(player, ProxyMessageType.LOGIN), 5L);
        }
    }

    /**
     * Checks whether a player is exempt from per-IP account limits: either it has the
     * multiple-accounts permission or its address is a loopback address.
     */
    public static boolean isExemptFromIpLimit(CommonService service, Player player, String ip) {
        return service.hasPermission(player, PlayerStatePermission.ALLOW_MULTIPLE_ACCOUNTS)
            || InternetProtocolUtils.isLoopbackAddress(ip);
    }

    /** Kicks the player on its owning thread with an already resolved message. */
    public static void kickPlayer(BukkitService bukkitService, Player player, String kickMessage) {
        bukkitService.scheduleSyncTaskFromOptionallyAsyncTask(player, () -> player.kickPlayer(kickMessage));
    }
}
