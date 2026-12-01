package fr.xephi.authme.listener;

import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.RegistrationSettings;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.entity.EntityEvent;
import org.bukkit.event.player.PlayerEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.stream.Stream;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link ListenerService}.
 */
@ExtendWith(MockitoExtension.class)
class ListenerServiceTest {

    private ListenerService listenerService;

    @Mock
    private Settings settings;

    @Mock
    private DataSource dataSource;

    @Mock
    private PlayerCache playerCache;

    @Mock
    private ValidationService validationService;

    @BeforeEach
    void setUpMocksAndService() {
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(true);
        listenerService = new ListenerService(settings, dataSource, playerCache, validationService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nonCancellableEvents")
    void shouldNotCancelEventWithoutUnauthenticatedPlayer(EntityEvent entityEvent, PlayerEvent playerEvent) {
        if (playerEvent == null) {
            assertThat(listenerService.shouldCancelEvent(entityEvent), equalTo(false));
            return;
        }
        Player player = playerEvent.getPlayer();
        if (player != null) {
            given(playerCache.isAuthenticated(player.getName())).willReturn(true);
        }
        assertThat(listenerService.shouldCancelEvent(playerEvent), equalTo(false));
    }

    @ParameterizedTest(name = "name={0}")
    @NullAndEmptySource
    void shouldNotCancelEventForPlayerWithoutName(String name) {
        Player player = mockPlayerWithName(name);

        assertThat(listenerService.shouldCancelEvent(player), equalTo(false));

        verifyNoInteractions(playerCache, dataSource, validationService);
    }

    private static Stream<Arguments> nonCancellableEvents() {
        return Stream.of(
            Arguments.of(eventWith(null), null),
            Arguments.of(eventWith(mock(Entity.class)), null),
            Arguments.of(null, new TestPlayerEvent(null)),
            Arguments.of(null, new TestPlayerEvent(mockPlayerWithName("example"))));
    }

    private static EntityEvent eventWith(Entity entity) {
        EntityEvent event = mock(EntityEvent.class);
        given(event.getEntity()).willReturn(entity);
        return event;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cancellationCases")
    void shouldCancelOnlyForUnauthenticatedPlayer(String playerName, boolean authenticated, boolean viaPlayer) {
        Player player = mockPlayerWithName(playerName);
        given(playerCache.isAuthenticated(playerName)).willReturn(authenticated);

        boolean cancel = viaPlayer
            ? listenerService.shouldCancelEvent(player)
            : listenerService.shouldCancelEvent(eventWith(player));
        assertThat(cancel, equalTo(!authenticated));
        verify(playerCache).isAuthenticated(playerName);
        // makes sure the setting is checked first = avoid unnecessary DB operation
        verifyNoInteractions(dataSource);
    }

    private static Stream<Arguments> cancellationCases() {
        return Stream.of(Arguments.of("Bobby", true, false), Arguments.of("Tester", false, false),
            Arguments.of("player", false, true));
    }

    @Test
    void shouldAllowUnloggedPlayerForOptionalRegistration() {
        String playerName = "myPlayer1";
        Player player = mockPlayerWithName(playerName);
        given(playerCache.isAuthenticated(playerName)).willReturn(false);
        given(settings.getProperty(RegistrationSettings.FORCE)).willReturn(false);
        listenerService.reload(settings);

        assertThat(listenerService.shouldCancelEvent(eventWith(player)), equalTo(false));
        verify(playerCache).isAuthenticated(playerName);
        verify(dataSource).isAuthAvailable(playerName);
    }

    @ParameterizedTest(name = "unrestricted={0}")
    @ValueSource(booleans = {true, false})
    void shouldAllowNonRegularPlayer(boolean unrestricted) {
        String playerName = unrestricted ? "Npc2" : "other_npc";
        Player player = mockPlayerWithName(playerName);
        if (unrestricted) {
            given(validationService.isUnrestricted(playerName)).willReturn(true);
        } else {
            given(player.hasMetadata("NPC")).willReturn(true);
        }

        assertThat(listenerService.shouldCancelEvent(eventWith(player)), equalTo(false));
        verifyNoInteractions(dataSource);
    }

    /**
     * Test implementation of {@link PlayerEvent}.
     */
    private static final class TestPlayerEvent extends PlayerEvent {
        TestPlayerEvent(Player player) {
            super(player);
        }

        @Override
        public HandlerList getHandlers() {
            return null;
        }
    }
}
