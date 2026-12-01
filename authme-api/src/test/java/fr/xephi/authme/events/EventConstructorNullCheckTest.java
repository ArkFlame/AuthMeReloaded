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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Constructor nullability contract. Events that merely store a player or a field stay tolerant for
 * compatibility with plugins that pass {@code null}; events that dereference the player while building
 * their snapshot cannot work without it and reject it with a named message.
 */
class EventConstructorNullCheckTest {
    private final Player player = EventTestFixtures.player();

    @ParameterizedTest(name = "{0}")
    @MethodSource("tolerantPlayerEvents")
    void toleratesNullPlayer(String name, Function<Player, Player> playerGetter) {
        assertNull(playerGetter.apply(null), name);
    }

    private static Stream<Arguments> tolerantPlayerEvents() {
        return Stream.of(
            Arguments.of("login", (Function<Player, Player>) p -> new LoginEvent(p).getPlayer()),
            Arguments.of("logout", (Function<Player, Player>) p -> new LogoutEvent(p).getPlayer()),
            Arguments.of("register", (Function<Player, Player>) p -> new RegisterEvent(p).getPlayer()),
            Arguments.of("failedLogin", (Function<Player, Player>) p -> new FailedLoginEvent(p, false).getPlayer()),
            Arguments.of("restoreSession", (Function<Player, Player>) p -> new RestoreSessionEvent(p, false).getPlayer()),
            Arguments.of("restoreInventory", (Function<Player, Player>) p -> new RestoreInventoryEvent(p).getPlayer()),
            Arguments.of("preLogin", (Function<Player, Player>) p -> new AuthMeAsyncPreLoginEvent(p, false).getPlayer()),
            Arguments.of("preRegister", (Function<Player, Player>) p -> new AuthMeAsyncPreRegisterEvent(p, false).getPlayer()),
            Arguments.of("unregisterByPlayer", (Function<Player, Player>) p -> new UnregisterByPlayerEvent(p, false).getPlayer()),
            Arguments.of("preAuth", (Function<Player, Player>) p ->
                new PlayerPreAuthEvent(p, true, PlayerPreAuthEvent.Source.JOIN, false).getPlayer()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dereferencingPlayerEvents")
    void rejectsNullPlayer(String name, Function<Player, CustomEvent> constructor) {
        NullPointerException exception = assertThrows(NullPointerException.class, () -> constructor.apply(null));
        assertThat(name, exception.getMessage(), equalTo("player"));
    }

    private static Stream<Arguments> dereferencingPlayerEvents() {
        Location to = EventTestFixtures.location();
        return Stream.of(
            Arguments.of("teleport", (Function<Player, CustomEvent>) p -> new AuthMeTeleportEvent(p, to)),
            Arguments.of("firstSpawn", (Function<Player, CustomEvent>) p -> new FirstSpawnTeleportEvent(p, to)),
            Arguments.of("spawn", (Function<Player, CustomEvent>) p -> new SpawnTeleportEvent(p, to, false)),
            Arguments.of("protectInventory", (Function<Player, CustomEvent>) p -> new ProtectInventoryEvent(p, false)));
    }

    @Test
    void toleratesNullUnregisteredNameAndInitiator() {
        UnregisterByAdminEvent event = new UnregisterByAdminEvent(player, null, false, null);
        assertNull(event.getPlayerName());
        assertNull(event.getInitiator());
        assertThat(event.getPlayer(), equalTo(player));
    }

    @Test
    void toleratesNullEmails() {
        EmailChangedEvent event = new EmailChangedEvent(player, null, null, false);
        assertNull(event.getOldEmail());
        assertNull(event.getNewEmail());
        assertThat(event.getPlayer(), equalTo(player));
    }

    @Test
    void toleratesNullJoinSource() {
        PlayerPreAuthEvent event = new PlayerPreAuthEvent(player, true, null, false);
        assertNull(event.getSource());
    }

    @Test
    void toleratesNullPreJoinOptionalFields() {
        PreJoinDialogEvent event = new PreJoinDialogEvent(
            "Player", null, null, PreJoinDialogEvent.DialogType.LOGIN, true, true);
        assertThat(event.getPlayerName(), equalTo("Player"));
        assertThat(event.getDialogType(), equalTo(PreJoinDialogEvent.DialogType.LOGIN));
        assertNull(event.getPlayerId());
        assertNull(event.getAddress());
    }

    @Test
    void rejectsNullPreJoinName() {
        NullPointerException exception = assertThrows(NullPointerException.class,
            () -> new PreJoinDialogEvent(null, null, null, PreJoinDialogEvent.DialogType.LOGIN, true, true));
        assertThat(exception.getMessage(), equalTo("playerName"));
    }

    @Test
    void rejectsNullPreJoinDialogType() {
        NullPointerException exception = assertThrows(NullPointerException.class,
            () -> new PreJoinDialogEvent("Player", null, null, null, true, true));
        assertThat(exception.getMessage(), equalTo("dialogType"));
    }
}
