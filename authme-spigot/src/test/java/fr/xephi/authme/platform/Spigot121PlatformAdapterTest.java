package fr.xephi.authme.platform;

import fr.xephi.authme.listener.LegacyPlayerLoginListener;
import fr.xephi.authme.listener.LegacyPlayerSpawnLocationListener;
import fr.xephi.authme.listener.PlayerSignOpenListener;
import fr.xephi.authme.listener.PlayerPickupArrowListener;
import fr.xephi.authme.process.register.RegisterSecondaryArgument;
import fr.xephi.authme.process.register.RegistrationType;
import net.md_5.bungee.api.dialog.MultiActionDialog;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static fr.xephi.authme.platform.PlatformTestFixtures.expectedListeners;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

public class Spigot121PlatformAdapterTest {

    private final Spigot121PlatformAdapter adapter = new Spigot121PlatformAdapter();
    private final DialogWindowSpec dialog = new DialogWindowSpec("Title",
        List.of(new DialogInputSpec("password", "Password", 100)),
        "Submit",
        "Cancel",
        false,
        false,
        null);

    @Test
    public void getPlatformNameReturnsExpectedValue() {
        assertThat(adapter.getPlatformName(), is("spigot-1.21"));
    }

    @Test
    public void getCompatibilityErrorReturnsNullForCompatibleClasspath() {
        assertThat(adapter.getCompatibilityError(), is((String) null));
    }

    @Test
    public void isDialogSupportedReturnsTrueWhenApiIsOnClasspath() {
        // The BungeeCord dialog API is a test dependency, so DIALOG_AVAILABLE is true
        assertThat(adapter.isDialogSupported(), is(true));
    }

    @Test
    public void getListenersContainsCoreAndSpigotListeners() {
        assertThat(adapter.getListeners(), containsInAnyOrder(expectedListeners(
            LegacyPlayerLoginListener.class,
            LegacyPlayerSpawnLocationListener.class,
            PlayerPickupArrowListener.class,
            PlayerSignOpenListener.class)));
    }

    @Test
    public void showLoginDialogDelegatesToPlayer() {
        SpigotDialogPlayer player = mock(SpigotDialogPlayer.class);

        adapter.showLoginDialog(player, dialog);

        verify(player).showDialog(any(MultiActionDialog.class));
    }

    @Test
    public void showTotpDialogDelegatesToPlayer() {
        SpigotDialogPlayer player = mock(SpigotDialogPlayer.class);

        adapter.showTotpDialog(player, dialog);

        verify(player).showDialog(any(MultiActionDialog.class));
    }

    @Test
    public void showRegisterDialogDelegatesToPlayer() {
        SpigotDialogPlayer player = mock(SpigotDialogPlayer.class);

        adapter.showRegisterDialog(player, RegistrationType.PASSWORD, RegisterSecondaryArgument.NONE, dialog);

        verify(player).showDialog(any(MultiActionDialog.class));
    }

    @Test
    public void getPlayerRespawnLocationFallsBackToBedSpawnWhenApiMethodIsMissing() {
        Player player = mock(Player.class);
        Location bedSpawn = new Location(mock(World.class), 1.0, 2.0, 3.0);
        given(player.getRespawnLocation()).willThrow(new NoSuchMethodError("Player.getRespawnLocation"));
        given(player.getBedSpawnLocation()).willReturn(bedSpawn);

        assertThat(adapter.getPlayerRespawnLocation(player), is(bedSpawn));
    }
}
