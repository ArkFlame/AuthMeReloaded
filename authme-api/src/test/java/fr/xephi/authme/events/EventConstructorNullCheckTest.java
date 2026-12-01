package fr.xephi.authme.events;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.function.Function;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Documented non-null constructor arguments fail at construction, not in a listener. */
class EventConstructorNullCheckTest {

    private final Player player = EventTestFixtures.player();

    @ParameterizedTest(name = "{0}")
    @MethodSource("playerEvents")
    void rejectsNullPlayer(String name, Function<Player, CustomEvent> constructor) {
        NullPointerException exception = assertThrows(NullPointerException.class, () -> constructor.apply(null));
        assertThat(name, exception.getMessage(), equalTo("player"));
    }

    private static Stream<Arguments> playerEvents() {
        Location to = EventTestFixtures.location();
        return Stream.of(
            Arguments.of("login", (Function<Player, CustomEvent>) LoginEvent::new),
            Arguments.of("logout", (Function<Player, CustomEvent>) LogoutEvent::new),
            Arguments.of("register", (Function<Player, CustomEvent>) RegisterEvent::new),
            Arguments.of("failedLogin", (Function<Player, CustomEvent>) p -> new FailedLoginEvent(p, false)),
            Arguments.of("restoreSession", (Function<Player, CustomEvent>) p -> new RestoreSessionEvent(p, false)),
            Arguments.of("restoreInventory", (Function<Player, CustomEvent>) RestoreInventoryEvent::new),
            Arguments.of("preLogin", (Function<Player, CustomEvent>) p -> new AuthMeAsyncPreLoginEvent(p, false)),
            Arguments.of("preRegister", (Function<Player, CustomEvent>) p -> new AuthMeAsyncPreRegisterEvent(p, false)),
            Arguments.of("unregisterByPlayer", (Function<Player, CustomEvent>) p -> new UnregisterByPlayerEvent(p, false)),
            Arguments.of("teleport", (Function<Player, CustomEvent>) p -> new AuthMeTeleportEvent(p, to)),
            Arguments.of("firstSpawn", (Function<Player, CustomEvent>) p -> new FirstSpawnTeleportEvent(p, to)),
            Arguments.of("spawn", (Function<Player, CustomEvent>) p -> new SpawnTeleportEvent(p, to, false)),
            Arguments.of("protectInventory", (Function<Player, CustomEvent>) p -> new ProtectInventoryEvent(p, false)),
            Arguments.of("preAuth", (Function<Player, CustomEvent>) p ->
                new PlayerPreAuthEvent(p, true, PlayerPreAuthEvent.Source.JOIN, false)));
    }

    @Test
    void rejectsNullUnregisteredName() {
        NullPointerException exception = assertThrows(NullPointerException.class,
            () -> new UnregisterByAdminEvent(player, null, false, null));
        assertThat(exception.getMessage(), equalTo("playerName"));
    }

    @Test
    void rejectsNullNewEmailButAllowsMissingOldEmail() {
        NullPointerException exception = assertThrows(NullPointerException.class,
            () -> new EmailChangedEvent(player, null, null, false));
        assertThat(exception.getMessage(), equalTo("newEmail"));
    }

    @Test
    void rejectsNullJoinSource() {
        NullPointerException exception = assertThrows(NullPointerException.class,
            () -> new PlayerPreAuthEvent(player, true, null, false));
        assertThat(exception.getMessage(), equalTo("source"));
    }

    @Test
    void rejectsNullPreJoinPlayerName() {
        NullPointerException exception = assertThrows(NullPointerException.class,
            () -> new PreJoinDialogEvent(null, null, null, PreJoinDialogEvent.DialogType.LOGIN, true, true));
        assertThat(exception.getMessage(), equalTo("playerName"));
    }

    @Test
    void rejectsNullPreJoinDialogType() {
        NullPointerException exception = assertThrows(NullPointerException.class,
            () -> new PreJoinDialogEvent("Bobby", null, null, null, true, true));
        assertThat(exception.getMessage(), equalTo("dialogType"));
    }
}
