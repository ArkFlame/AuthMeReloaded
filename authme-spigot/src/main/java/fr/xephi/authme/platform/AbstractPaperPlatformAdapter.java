package fr.xephi.authme.platform;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.command.CommandDescription;
import fr.xephi.authme.command.CommandHandler;
import fr.xephi.authme.listener.EntityAirChangeListener;
import fr.xephi.authme.listener.EntityPickupItemListener;
import fr.xephi.authme.listener.PaperDialogFlowListener;
import fr.xephi.authme.listener.PaperLoginValidationListener;
import fr.xephi.authme.listener.PaperProxyAutoLoginListener;
import fr.xephi.authme.listener.PlayerOpenSignListener;
import fr.xephi.authme.listener.PlayerSwapHandItemsListener;
import fr.xephi.authme.process.register.RegisterSecondaryArgument;
import fr.xephi.authme.process.register.RegistrationType;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared platform adapter behavior for Paper-derived servers.
 */
public abstract class AbstractPaperPlatformAdapter extends AbstractSpigotPlatformAdapter {

    private static final boolean DIALOG_AVAILABLE = DialogApiAvailability.isPaperDialogAvailable();

    /** Paper API classes every Paper-derived platform requires. */
    private static final String[] PAPER_API_CLASSES = {
        "io.papermc.paper.event.player.AsyncChatEvent",
        "io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent",
        "io.papermc.paper.event.player.PlayerOpenSignEvent"
    };

    /** One pending teleport per player UUID; entries disappear on completion, quit or shutdown. */
    private final Map<UUID, PendingTeleport> pendingTeleports = new ConcurrentHashMap<>();
    private volatile boolean shutdown;

    @Override
    public void teleportPlayer(Player player, Location location) {
        UUID uuid = player.getUniqueId();
        // compute() atomically reads the pending teleport and installs the new one, so concurrent
        // teleports for the same player are applied in call order instead of racing each other.
        PendingTeleport pending = pendingTeleports.compute(uuid, (ignoredId, previous) -> {
            PendingTeleport next = new PendingTeleport(player, location);
            if (previous == null) {
                CompletableFuture<Boolean> teleport = player.teleportAsync(location);
                next.setSource(teleport);
                teleport.whenComplete(next::complete);
            } else {
                previous.future.whenComplete((ignoredResult, ignoredError) -> runChainedTeleport(next));
            }
            return next;
        });
        pending.future.whenComplete((ignoredResult, ignoredError) -> pendingTeleports.remove(uuid, pending));
        // A shutdown racing with this call must not strand the entry installed above.
        if (shutdown) {
            discard(uuid, pending);
        }
    }

    /** Drops a single pending teleport, cancelling its result because the player is no longer online. */
    public void onPlayerQuit(Player player) {
        if (player != null) {
            discard(player.getUniqueId(), null);
        }
    }

    /** Releases every captured Player/Location. Repeated calls are harmless. */
    public void shutdown() {
        if (shutdown) {
            return;
        }
        synchronized (this) {
            if (shutdown) {
                return;
            }
            shutdown = true;
            for (PendingTeleport pending : pendingTeleports.values()) {
                pending.cancel();
            }
            pendingTeleports.clear();
        }
    }

    /** Package-private test hook: number of teleports still holding player state. */
    int pendingTeleportCount() {
        return pendingTeleports.size();
    }

    /** Package-private test hook: the pending future for a player, or {@code null}. */
    CompletableFuture<Boolean> pendingTeleportFuture(UUID uuid) {
        PendingTeleport pending = pendingTeleports.get(uuid);
        return pending == null ? null : pending.future;
    }

    private void discard(UUID uuid, PendingTeleport expected) {
        PendingTeleport pending = expected == null
            ? pendingTeleports.remove(uuid) : pendingTeleports.remove(uuid, expected) ? expected : null;
        if (pending != null) {
            pending.cancel();
        }
    }

    private void runChainedTeleport(PendingTeleport pending) {
        if (pending.isCleared()) {
            pending.future.complete(false);
            return;
        }
        try {
            AuthMe plugin = JavaPlugin.getPlugin(AuthMe.class);
            if (pending.player.getScheduler().run(plugin,
                ignored -> startChainedTeleport(pending),
                () -> pending.future.complete(false)) == null) {
                pending.future.complete(false);
            }
        } catch (RuntimeException e) {
            // Completing here also triggers the whenComplete callback that removes the map entry.
            pending.completeExceptionally(e);
        }
    }

    /** Never leaves the result incomplete, or every later teleport of this player would wait on it forever. */
    private static void startChainedTeleport(PendingTeleport pending) {
        Player player = pending.player;
        Location location = pending.location;
        if (player == null || location == null) {
            pending.future.complete(false);
            return;
        }
        try {
            CompletableFuture<Boolean> teleport = player.teleportAsync(location);
            pending.setSource(teleport);
            teleport.whenComplete(pending::complete);
        } catch (RuntimeException e) {
            pending.completeExceptionally(e);
        }
    }

    /** Holds the mutable player/location pair so cleanup can release them without losing a live result. */
    private static final class PendingTeleport {

        private final CompletableFuture<Boolean> future = new CompletableFuture<>();
        private volatile Player player;
        private volatile Location location;
        private volatile CompletableFuture<Boolean> source;

        PendingTeleport(Player player, Location location) {
            this.player = player;
            this.location = location;
        }

        boolean isCleared() {
            return player == null || location == null;
        }

        void setSource(CompletableFuture<Boolean> teleport) {
            source = teleport;
            // A quit or disable may have arrived between scheduling and starting the teleport.
            if (isCleared()) {
                teleport.cancel(false);
            }
        }

        void complete(Boolean result, Throwable error) {
            if (error == null) {
                future.complete(result);
            } else {
                future.completeExceptionally(error);
            }
            clear();
        }

        void completeExceptionally(Throwable error) {
            future.completeExceptionally(error);
            clear();
        }

        void cancel() {
            clear();
            CompletableFuture<Boolean> teleport = source;
            if (teleport != null) {
                teleport.cancel(false);
            }
            future.cancel(false);
        }

        void clear() {
            player = null;
            location = null;
        }
    }

    @Override
    public Location getPlayerRespawnLocation(Player player) {
        return player.getRespawnLocation();
    }

    @Override
    public String getKickReason(PlayerKickEvent event) {
        return PlainTextComponentSerializer.plainText().serialize(event.reason());
    }

    @Override
    public boolean isDialogSupported() {
        return DIALOG_AVAILABLE;
    }

    @Override
    public void showLoginDialog(Player player, DialogWindowSpec dialog) {
        if (DIALOG_AVAILABLE) PaperDialogHelper.showLoginDialog(player, dialog);
    }

    @Override
    public void showTotpDialog(Player player, DialogWindowSpec dialog) {
        if (DIALOG_AVAILABLE) PaperDialogHelper.showTotpDialog(player, dialog);
    }

    @Override
    public void showRegisterDialog(Player player, RegistrationType type,
                                   RegisterSecondaryArgument secondArg, DialogWindowSpec dialog) {
        if (DIALOG_AVAILABLE) {
            PaperDialogHelper.showRegisterDialog(player, type, secondArg, dialog);
        }
    }

    @Override
    public void showRecoveryCodeDialog(Player player, DialogWindowSpec dialog) {
        if (DIALOG_AVAILABLE) PaperDialogHelper.showRecoveryCodeDialog(player, dialog);
    }

    @Override
    public void showNewPasswordDialog(Player player, DialogWindowSpec dialog) {
        if (DIALOG_AVAILABLE) PaperDialogHelper.showNewPasswordDialog(player, dialog);
    }

    @Override
    public void closeDialog(Player player) {
        if (DIALOG_AVAILABLE) PaperDialogHelper.closeDialog(player);
    }

    @Override
    public void registerCommands(AuthMe plugin, CommandHandler commandHandler, Collection<CommandDescription> commands) {
        new PaperBrigadierCommandRegistrar(commandHandler::processCommand, commandHandler::getTabCompletions)
            .registerCommands(plugin, commands);
    }

    @Override
    public List<Class<? extends Listener>> getListeners() {
        return EventRegistrationAdapter.combineListeners(
            EventRegistrationAdapter.getCommonListeners(),
            List.of(PlayerSwapHandItemsListener.class, EntityAirChangeListener.class, EntityPickupItemListener.class),
            getPlatformListeners());
    }

    /**
     * Returns the listeners specific to the concrete Paper-derived platform.
     *
     * @return the platform-specific listeners
     */
    protected List<Class<? extends Listener>> getPlatformListeners() {
        return List.of();
    }

    /**
     * Builds the listener list shared by Paper-derived platforms.
     *
     * @param chatListener the platform's chat listener
     * @param spawnListener the platform's spawn-location listener
     * @return the platform listeners in registration order
     */
    protected final List<Class<? extends Listener>> getPaperListeners(
            Class<? extends Listener> chatListener, Class<? extends Listener> spawnListener) {
        return List.<Class<? extends Listener>>of(
            chatListener,
            PaperDialogFlowListener.class,
            PaperProxyAutoLoginListener.class,
            PaperTeleportShutdownListener.class,
            spawnListener,
            PaperLoginValidationListener.class,
            PlayerOpenSignListener.class);
    }

    /**
     * Checks the shared Paper API classes, plus any platform-specific ones supplied by the caller.
     *
     * @param errorMessage the message to return when a class is missing
     * @param platformClasses additional classes the concrete platform requires
     * @return the compatibility error, or {@code null} when all classes are present
     */
    protected final String getPaperCompatibilityError(String errorMessage, String... platformClasses) {
        String platformError = getCompatibilityError(errorMessage, platformClasses);
        return platformError != null ? platformError : getCompatibilityError(errorMessage, PAPER_API_CLASSES);
    }

    @Override
    public boolean isProxyForwardingEnabled() {
        return super.isProxyForwardingEnabled() || isPaperVelocityForwardingEnabled();
    }

    private static boolean isPaperVelocityForwardingEnabled() {
        return VelocityForwardingAccess.isEnabled();
    }
}
