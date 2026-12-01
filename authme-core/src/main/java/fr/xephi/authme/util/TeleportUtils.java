package fr.xephi.authme.util;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Utility for teleporting players, preferring the asynchronous API when the server supports it.
 * Ported from HaHaWTH/AuthMeReReloaded.
 */
public final class TeleportUtils {

    private static final ConsoleLogger logger = ConsoleLoggerFactory.get(TeleportUtils.class);
    private static final AtomicBoolean ASYNC_FALLBACK_LOGGED = new AtomicBoolean();
    private static final MethodHandle TELEPORT_ASYNC_METHOD = findTeleportAsyncMethod();

    private TeleportUtils() {
    }

    /**
     * Teleports a player to the given location.
     *
     * @param player the player to teleport
     * @param location the destination
     */
    public static void teleport(Player player, Location location) {
        if (TELEPORT_ASYNC_METHOD != null) {
            try {
                TELEPORT_ASYNC_METHOD.invoke(player, location);
                return;
            } catch (VirtualMachineError e) {
                throw e;
            } catch (Throwable e) {
                logAsyncFallback(e);
                // fall back to the regular teleport below
            }
        }
        player.teleport(location);
    }

    /** Reports the first async-teleport failure only, since teleports happen on every login. */
    static void logAsyncFallback(Throwable e) {
        if (ASYNC_FALLBACK_LOGGED.compareAndSet(false, true)) {
            logger.logException("Async teleport failed; falling back to synchronous teleport:", e);
        }
    }

    private static MethodHandle findTeleportAsyncMethod() {
        try {
            return MethodHandles.lookup().findVirtual(Player.class, "teleportAsync",
                MethodType.methodType(CompletableFuture.class, Location.class));
        } catch (NoSuchMethodException | IllegalAccessException e) {
            return null;
        }
    }
}
