package fr.xephi.authme.service;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.events.RestoreSessionEvent;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.permission.PlayerStatePermission;
import fr.xephi.authme.settings.properties.PluginSettings;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Stream;
import org.mockito.InOrder;

import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static fr.xephi.authme.process.ProcessTestFixtures.mockPlayer;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/**
 * Test for {@link SessionService}.
 */
class SessionServiceTest extends SessionServiceTestFixture {

    private static final String NAME = "Bobby";
    private static final String IP = "127.3.12.15";

    @BeforeEach
    void createSessionService() {
        createService(8, null);
    }

    @Test
    void shouldCheckSessionsEnabledSetting() {
        // given
        Player player = mock(Player.class);
        given(commonService.getProperty(PluginSettings.SESSIONS_ENABLED)).willReturn(false);
        sessionService.reload();

        // when
        boolean result = sessionService.canResumeSession(player);

        // then
        assertThat(result, equalTo(false));
        verifyNoInteractions(dataSource);
    }

    @Test
    void shouldCheckIfUserHasSession() {
        // given
        Player player = mockPlayerWithName(NAME);
        given(dataSource.hasSession(NAME)).willReturn(false);

        // when
        boolean result = sessionService.canResumeSession(player);

        // then
        assertThat(result, equalTo(false));
        verify(commonService).getProperty(PluginSettings.SESSIONS_ENABLED);
        verify(commonService).getProperty(PluginSettings.SESSIONS_TIMEOUT);
        verifyNoMoreInteractions(commonService);
        verify(dataSource, only()).hasSession(NAME);
    }

    @Test
    void shouldCacheSessionTimeoutAcrossChecks() {
        given(commonService.getProperty(PluginSettings.SESSIONS_TIMEOUT)).willReturn(100);
        sessionService.reload();
        Player player = givenSession(NAME, IP, playerAuth(NAME, System.currentTimeMillis() - 60 * 1000, IP));
        given(bukkitService.createAndCallEvent(any(Function.class))).willReturn(new RestoreSessionEvent(player, false));

        assertThat(sessionService.canResumeSession(player), equalTo(true));
        assertThat(sessionService.canResumeSession(player), equalTo(true));

        // Read only on construction and reload, not on every resume attempt.
        verify(commonService, times(2)).getProperty(PluginSettings.SESSIONS_TIMEOUT);
    }

    @Test
    void shouldCheckLastLoginDate() {
        Player player = givenSession(NAME, IP, playerAuth(NAME, System.currentTimeMillis() - 10 * 60 * 1000, IP));

        assertSessionRefused(player, NAME);
    }

    @ParameterizedTest
    @MethodSource("invalidAuths")
    void shouldRefuseSessionWithoutValidAuth(PlayerAuth auth) {
        Player player = givenSession(NAME, IP, auth);

        assertSessionRefused(player, NAME);
    }

    @Test
    void shouldCheckLastLoginIp() {
        Player player = givenSession(NAME, IP, playerAuth(NAME, System.currentTimeMillis() - 7 * 60 * 1000, "8.8.8.8"));

        assertSessionRefused(player, NAME);
        verify(commonService).send(player, MessageKey.SESSION_EXPIRED);
    }

    @Test
    void shouldEmitEventForValidSession() {
        // given
        Player player = givenSession(NAME, IP, playerAuth(NAME, System.currentTimeMillis() - 7 * 60 * 1000, IP));
        RestoreSessionEvent event = spy(new RestoreSessionEvent(player, false));
        given(bukkitService.createAndCallEvent(any(Function.class))).willReturn(event);

        // when
        boolean result = sessionService.canResumeSession(player);

        // then
        assertThat(result, equalTo(true));
        verify(commonService).getProperty(PluginSettings.SESSIONS_ENABLED);
        verify(commonService).getProperty(PluginSettings.SESSIONS_TIMEOUT);
        verifyNoMoreInteractions(commonService);
        verify(dataSource).setUnlogged(NAME);
        verify(dataSource).revokeSession(NAME);
        verify(event).isCancelled();
    }

    @Test
    void slowEventListenerDoesNotBlockAnotherSessionCheck() throws Exception {
        // given
        CountDownLatch listenerEntered = new CountDownLatch(1);
        CountDownLatch releaseListener = new CountDownLatch(1);
        AtomicBoolean firstEvent = new AtomicBoolean(true);
        Player player = givenSession(NAME, IP, playerAuth(NAME, System.currentTimeMillis() - 60 * 1000, IP));
        String otherName = "Ricky";
        String otherIp = "127.3.12.16";
        Player other = mockPlayer(otherName, otherIp);
        given(dataSource.hasSession(otherName)).willReturn(true);
        given(dataSource.getAuth(otherName))
            .willReturn(playerAuth(otherName, System.currentTimeMillis() - 60 * 1000, otherIp));
        given(bukkitService.createAndCallEvent(any(Function.class))).willAnswer(invocation -> {
            if (firstEvent.compareAndSet(true, false)) {
                listenerEntered.countDown();
                if (!releaseListener.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Slow listener was never released");
                }
                return new RestoreSessionEvent(player, false);
            }
            return new RestoreSessionEvent(other, false);
        });
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            // when: the first join is parked inside its synchronous event listener
            Future<Boolean> first = executor.submit(() -> sessionService.canResumeSession(player));
            assertThat(listenerEntered.await(5, TimeUnit.SECONDS), equalTo(true));
            Future<Boolean> second = executor.submit(() -> sessionService.canResumeSession(other));

            // then: the second check completes while the first listener is still blocked
            assertThat(second.get(2, TimeUnit.SECONDS), equalTo(true));
            releaseListener.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS), equalTo(true));
        } finally {
            releaseListener.countDown();
            executor.shutdownNow();
        }
        verify(dataSource).revokeSession(NAME);
        verify(dataSource).revokeSession(otherName);
    }

    @Test
    void concurrentResumeChecksForSamePlayerDoNotBlockOnEachOtherAndResumeOnce() throws Exception {
        // given: the datasource blocks the first caller inside its session lookup
        CountDownLatch dbEntered = new CountDownLatch(1);
        CountDownLatch releaseDb = new CountDownLatch(1);
        Player first = mockPlayer(NAME, IP);
        Player second = mockPlayerWithName(NAME);
        given(dataSource.hasSession(NAME)).willAnswer(invocation -> {
            dbEntered.countDown();
            if (!releaseDb.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Datasource lookup was never released");
            }
            return true;
        });
        given(dataSource.getAuth(NAME)).willReturn(playerAuth(NAME, System.currentTimeMillis() - 60 * 1000, IP));
        given(bukkitService.createAndCallEvent(any(Function.class)))
            .willReturn(new RestoreSessionEvent(first, false));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            // when: the first join is parked in the datasource call
            Future<Boolean> firstResult = executor.submit(() -> sessionService.canResumeSession(first));
            assertThat(dbEntered.await(5, TimeUnit.SECONDS), equalTo(true));
            Future<Boolean> secondResult = executor.submit(() -> sessionService.canResumeSession(second));

            // then: the in-flight claim rejects the second attempt instead of queueing behind the monitor
            assertThat(secondResult.get(2, TimeUnit.SECONDS), equalTo(false));
            releaseDb.countDown();
            assertThat(firstResult.get(5, TimeUnit.SECONDS), equalTo(true));
        } finally {
            releaseDb.countDown();
            executor.shutdownNow();
        }
        // and the session was resumed exactly once
        verify(dataSource, times(1)).revokeSession(NAME);
    }

    @Test
    void failedClaimReleasesInFlightSlot() {
        Player player = mockPlayerWithName(NAME);
        given(dataSource.hasSession(NAME)).willReturn(false);

        assertThat(sessionService.canResumeSession(player), equalTo(false));
        assertThat(sessionService.canResumeSession(player), equalTo(false));

        // The slot was released after the first failed lookup, so the second call reaches the datasource again.
        verify(dataSource, times(2)).hasSession(NAME);
    }

    @Test
    void cancelledRestoreEventKeepsStoredSession() {
        Player player = givenSession(NAME, IP, playerAuth(NAME, System.currentTimeMillis() - 60 * 1000, IP));
        given(bukkitService.createAndCallEvent(any(Function.class))).willAnswer(invocation -> {
            RestoreSessionEvent event = new RestoreSessionEvent(player, false);
            event.setCancelled(true);
            return event;
        });

        assertThat(sessionService.canResumeSession(player), equalTo(false));

        // The session was not consumed, so it must still be stored and resumable later.
        verify(dataSource, never()).revokeSession(NAME);
        verify(dataSource, never()).setUnlogged(NAME);
    }

    @Test
    void restoreEventFiresBeforeSessionIsRevoked() {
        Player player = givenSession(NAME, IP, playerAuth(NAME, System.currentTimeMillis() - 60 * 1000, IP));
        given(bukkitService.createAndCallEvent(any(Function.class)))
            .willReturn(new RestoreSessionEvent(player, false));

        assertThat(sessionService.canResumeSession(player), equalTo(true));

        InOrder order = inOrder(bukkitService, dataSource);
        order.verify(bukkitService).createAndCallEvent(any(Function.class));
        order.verify(dataSource).revokeSession(NAME);
    }

    @Test
    void consumedSessionCannotBeReplayed() {
        Player player = givenSession(NAME, IP, playerAuth(NAME, System.currentTimeMillis() - 60 * 1000, IP));
        // The stored session disappears once it has been revoked.
        given(dataSource.hasSession(NAME)).willReturn(true, false);
        given(bukkitService.createAndCallEvent(any(Function.class)))
            .willReturn(new RestoreSessionEvent(player, false));

        assertThat(sessionService.canResumeSession(player), equalTo(true));
        assertThat(sessionService.canResumeSession(player), equalTo(false));

        verify(dataSource, times(1)).revokeSession(NAME);
        verify(bukkitService, times(1)).createAndCallEvent(any(Function.class));
    }

    @Test
    void concurrentRestoreOfSameSessionSucceedsOnlyOnce() throws Exception {
        CountDownLatch listenerEntered = new CountDownLatch(1);
        CountDownLatch releaseListener = new CountDownLatch(1);
        Player first = mockPlayerWithName(NAME);
        Player second = mockPlayerWithName(NAME);
        given(dataSource.getAuth(NAME)).willReturn(playerAuth(NAME, System.currentTimeMillis() - 60 * 1000, IP));
        given(dataSource.hasSession(NAME)).willReturn(true);
        given(bukkitService.createAndCallEvent(any(Function.class))).willAnswer(invocation -> {
            listenerEntered.countDown();
            if (!releaseListener.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Restore listener was never released");
            }
            return new RestoreSessionEvent(first, false);
        });
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> firstResult = executor.submit(() -> sessionService.canResumeSession(first));
            assertThat(listenerEntered.await(5, TimeUnit.SECONDS), equalTo(true));
            Future<Boolean> secondResult = executor.submit(() -> sessionService.canResumeSession(second));

            assertThat(secondResult.get(2, TimeUnit.SECONDS), equalTo(false));
            releaseListener.countDown();
            assertThat(firstResult.get(5, TimeUnit.SECONDS), equalTo(true));
        } finally {
            releaseListener.countDown();
            executor.shutdownNow();
        }
        verify(dataSource, times(1)).revokeSession(NAME);
    }

    @Test
    void shouldHandlePlayerAuthWithNullLastIp() {
        Player player = givenSession("Charles", "144.117.118.145",
            playerAuth("Charles", System.currentTimeMillis() - 2, null));

        assertSessionRefused(player, "Charles");
    }

    @Test
    void shouldNotResumeSessionForPlayerWithDisabledSessionPermission() {
        // given
        Player player = mockPlayerWithName(NAME);
        given(permissionsManager.hasPermission(player, PlayerStatePermission.DISABLE_SESSION)).willReturn(true);

        // when
        assertThat(sessionService.canResumeSession(player), equalTo(false));

        // then: resumption is impossible, so the stored session is left untouched
        verifyNoInteractions(dataSource);
        verifyNoInteractions(bukkitService);
    }

    @ParameterizedTest(name = "recent session with timeout {0}")
    @ValueSource(ints = {8, Integer.MAX_VALUE})
    void shouldAcceptRecentSession(int sessionsTimeout) {
        // given
        Player player = givenSession(NAME, IP, playerAuth(NAME, System.currentTimeMillis() - 60 * 1000, IP));
        given(commonService.getProperty(PluginSettings.SESSIONS_TIMEOUT)).willReturn(sessionsTimeout);
        sessionService.reload();
        given(bukkitService.createAndCallEvent(any(Function.class))).willReturn(new RestoreSessionEvent(player, false));

        // when
        boolean result = sessionService.canResumeSession(player);

        // then
        assertThat(result, equalTo(true));
    }

    @ParameterizedTest(name = "hasValidSession with disabled-session permission: {0}")
    @ValueSource(booleans = {true, false})
    void shouldReportValidSessionDependingOnPermission(boolean hasDisabledSessionPermission) {
        given(dataSource.hasSession(NAME)).willReturn(true);
        if (hasDisabledSessionPermission) {
            given(permissionsManager.hasPermissionOffline(NAME, PlayerStatePermission.DISABLE_SESSION))
                .willReturn(true);
        } else {
            given(dataSource.getAuth(NAME)).willReturn(playerAuth(NAME, System.currentTimeMillis() - 60 * 1000, IP));
        }

        boolean result = sessionService.hasValidSession(NAME, IP);

        assertThat(result, equalTo(!hasDisabledSessionPermission));
        if (hasDisabledSessionPermission) {
            verify(dataSource, only()).hasSession(NAME);
        } else {
            verify(permissionsManager).hasPermissionOffline(NAME, PlayerStatePermission.DISABLE_SESSION);
        }
    }

    @ParameterizedTest(name = "disabled-session permission: {0}")
    @ValueSource(booleans = {true, false})
    void shouldGrantSessionDependingOnPermission(boolean hasDisabledSessionPermission) {
        Player player = mock(Player.class);
        if (hasDisabledSessionPermission) {
            given(permissionsManager.hasPermission(player, PlayerStatePermission.DISABLE_SESSION)).willReturn(true);
        } else {
            given(player.getName()).willReturn("bobby");
        }

        sessionService.grantSession(player);

        if (hasDisabledSessionPermission) {
            verifyNoInteractions(dataSource);
        } else {
            verify(dataSource, only()).grantSession("bobby");
        }
    }

    @ParameterizedTest
    @MethodSource("invalidTimestamps")
    void shouldRefuseSessionForInvalidLastLoginTimestamp(long lastLogin) {
        Player player = givenSession(NAME, IP, playerAuth(NAME, lastLogin, IP));

        assertSessionRefused(player, NAME);
    }

    private void assertSessionRefused(Player player, String expectedName) {
        assertThat(sessionService.canResumeSession(player), equalTo(false));
        // A session that cannot be resumed must not be revoked.
        verify(dataSource, never()).setUnlogged(expectedName);
        verify(dataSource, never()).revokeSession(expectedName);
    }

    private static Stream<Arguments> invalidAuths() {
        return Stream.of(
            Arguments.of(playerAuth(NAME, null, IP)),
            Arguments.of((PlayerAuth) null));
    }

    private static Stream<Arguments> invalidTimestamps() {
        return Stream.of(
            Arguments.of(-1L),
            Arguments.of(Long.MIN_VALUE),
            Arguments.of(System.currentTimeMillis() + 60 * 1000));
    }

    private static PlayerAuth playerAuth(String name, Long lastLogin, String lastIp) {
        return PlayerAuth.builder().name(name).lastLogin(lastLogin).lastIp(lastIp).build();
    }

    private Player givenSession(String name, String ip, PlayerAuth auth) {
        Player player = mockPlayer(name, ip);
        given(dataSource.hasSession(name)).willReturn(true);
        given(dataSource.getAuth(name)).willReturn(auth);
        return player;
    }
}
