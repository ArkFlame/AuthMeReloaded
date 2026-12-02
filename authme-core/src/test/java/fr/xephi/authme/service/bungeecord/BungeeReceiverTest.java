package fr.xephi.authme.service.bungeecord;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.ProxySessionManager;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.process.Management;
import fr.xephi.authme.proxy.ProxyMessageType;
import fr.xephi.authme.security.HashUtils;
import fr.xephi.authme.service.ProxyLoginRequestValidator;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.PremiumSettings;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockMakers;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToRunTaskAsynchronously;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToScheduleSyncTaskFromOptionallyAsyncTask;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class BungeeReceiverTest extends BungeeTestFixture {

    private static final String SHARED_SECRET = "5f0c2a9e7b1d4386ac92e0f4b7d18a63";
    private static final String PLAYER_NAME = "Bobby";



    @Mock(mockMaker = MockMakers.INLINE)
    private ProxySessionManager proxySessionManager;

    @Mock(mockMaker = MockMakers.INLINE)
    private Management management;

    @Mock(mockMaker = MockMakers.INLINE)
    private BungeeSender bungeeSender;

    @Mock(mockMaker = MockMakers.INLINE)
    private DataSource dataSource;

    @Mock(mockMaker = MockMakers.INLINE)
    private ProxyLoginRequestValidator proxyLoginRequestValidator;




    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void enablePremium() {
        given(settings.getProperty(PremiumSettings.ENABLE_PREMIUM)).willReturn(true);
    }

    @Test
    void shouldRegisterIncomingChannelWhenEnabled() {
        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true);

        newReceiver();

        verify(messenger).registerIncomingPluginChannel(eq(plugin), eq("authme:main"), any(BungeeReceiver.class));
    }

    @Test
    void shouldUnregisterIncomingChannelWhenDisabledOnReload() {
        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true, false);

        BungeeReceiver bungeeReceiver = newReceiver();
        bungeeReceiver.reload(settings);

        verify(messenger).registerIncomingPluginChannel(plugin, "authme:main", bungeeReceiver);
        verify(messenger).unregisterIncomingPluginChannel(plugin, "authme:main", bungeeReceiver);
    }

    @Test
    void shouldQueueSessionAndForceLoginWhenPerformLoginReceivedForOnlinePlayer() {
        // given
        long timestamp = System.currentTimeMillis();
        String hmac = HashUtils.hmacSha256(SHARED_SECRET, PLAYER_NAME + ":" + timestamp + ":");
        givenBungeeReceiverReady();

        Player player = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        given(player.getName()).willReturn(PLAYER_NAME);
        given(player.isOnline()).willReturn(true);
        given(bukkitService.getPlayerExact(PLAYER_NAME)).willReturn(player);
        given(proxyLoginRequestValidator.validate(player, null)).willReturn(true);

        BungeeReceiver receiver = newReceiver();

        byte[] payload = buildPerformLoginPayload(PLAYER_NAME, timestamp, hmac);

        // when
        receiver.onPluginMessageReceived("authme:main", player, payload);

        // then
        verify(proxySessionManager).processProxySessionMessage(PLAYER_NAME, null);
        verify(proxySessionManager).removeLoginRequest(PLAYER_NAME);
        verify(management).forceLoginFromProxy(player);
        verify(bungeeSender).sendAuthMeBungeecordMessage(player, ProxyMessageType.PERFORM_LOGIN_ACK);
    }

    @Test
    void shouldOnlyQueueSessionWhenPerformLoginReceivedForOfflinePlayer() {
        // given
        long timestamp = System.currentTimeMillis();
        String hmac = HashUtils.hmacSha256(SHARED_SECRET, PLAYER_NAME + ":" + timestamp + ":");
        givenBungeeReceiverReady();
        given(bukkitService.getPlayerExact(PLAYER_NAME)).willReturn(null);

        BungeeReceiver receiver = newReceiver();

        Player carrier = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        byte[] payload = buildPerformLoginPayload(PLAYER_NAME, timestamp, hmac);

        // when
        receiver.onPluginMessageReceived("authme:main", carrier, payload);

        // then
        verify(proxySessionManager).processProxySessionMessage(PLAYER_NAME, null);
        verify(management, never()).forceLoginFromProxy(any(Player.class));
        verify(bungeeSender, never()).sendAuthMeBungeecordMessage(any(), any());
    }

    @Test
    void shouldFinalizePremiumLoginWhenValidateAcceptsVerifiedUuid() {
        // given
        UUID verifiedUuid = UUID.fromString("8d6d0684-d8b4-4d40-8d2d-0dd4df5555c8");
        long timestamp = System.currentTimeMillis();
        String hmac = HashUtils.hmacSha256(SHARED_SECRET, PLAYER_NAME + ":" + timestamp + ":" + verifiedUuid);
        givenBungeeReceiverReady();
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        setBukkitServiceToScheduleSyncEntityTaskFromOptionallyAsyncTask(bukkitService);

        Player player = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        given(player.isOnline()).willReturn(true);
        given(bukkitService.getPlayerExact(PLAYER_NAME)).willReturn(player);
        given(proxyLoginRequestValidator.validate(player, verifiedUuid)).willReturn(true);

        BungeeReceiver receiver = newReceiver();

        byte[] payload = buildPerformLoginPayload(PLAYER_NAME, timestamp, verifiedUuid.toString(), hmac);

        // when
        receiver.onPluginMessageReceived("authme:main", player, payload);

        // then
        verify(proxySessionManager).processProxySessionMessage(PLAYER_NAME, verifiedUuid);
        verify(management).forceLoginFromProxy(player);
        verify(bungeeSender).sendAuthMeBungeecordMessage(player, ProxyMessageType.PERFORM_LOGIN_ACK);
    }

    @Test
    void shouldRemoveQueuedRequestWhenPremiumValidateRejects() {
        // given
        UUID verifiedUuid = UUID.fromString("8d6d0684-d8b4-4d40-8d2d-0dd4df5555c8");
        long timestamp = System.currentTimeMillis();
        String hmac = HashUtils.hmacSha256(SHARED_SECRET, PLAYER_NAME + ":" + timestamp + ":" + verifiedUuid);
        givenBungeeReceiverReady();
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        Player player = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        given(player.isOnline()).willReturn(true);
        given(bukkitService.getPlayerExact(PLAYER_NAME)).willReturn(player);
        given(proxyLoginRequestValidator.validate(player, verifiedUuid)).willReturn(false);

        BungeeReceiver receiver = newReceiver();

        byte[] payload = buildPerformLoginPayload(PLAYER_NAME, timestamp, verifiedUuid.toString(), hmac);

        // when
        receiver.onPluginMessageReceived("authme:main", player, payload);

        // then
        verify(proxySessionManager).removeLoginRequest(PLAYER_NAME);
        verify(management, never()).forceLoginFromProxy(any(Player.class));
        verify(bungeeSender, never()).sendAuthMeBungeecordMessage(any(), any());
    }

    @Test
    void shouldValidateAndQueueConfigPhasePerformLogin() {
        // given
        long timestamp = System.currentTimeMillis();
        String hmac = HashUtils.hmacSha256(SHARED_SECRET, PLAYER_NAME + ":" + timestamp + ":");

        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true);
        given(settings.getProperty(HooksSettings.PROXY_SHARED_SECRET)).willReturn(SHARED_SECRET);

        BungeeReceiver receiver = newReceiver();

        byte[] payload = buildPerformLoginPayload(PLAYER_NAME, timestamp, hmac);

        // when
        String result = receiver.handleConfigPhasePerformLogin(payload);

        // then
        assertThat(result, equalTo("bobby"));
        verify(proxySessionManager).processProxySessionMessage(PLAYER_NAME, null);
        verify(management, never()).forceLoginFromProxy(any(Player.class));
    }

    @Test
    void shouldNotQueueConfigPhasePremiumUuidRejectedByValidator() {
        // given
        long timestamp = System.currentTimeMillis();
        String uuid = "11111111-2222-4333-8444-555555555555";
        String hmac = HashUtils.hmacSha256(SHARED_SECRET, PLAYER_NAME + ":" + timestamp + ":" + uuid);

        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true);
        given(settings.getProperty(HooksSettings.PROXY_SHARED_SECRET)).willReturn(SHARED_SECRET);
        given(proxyLoginRequestValidator.validateConfigPhase(any(), any())).willReturn(false);

        BungeeReceiver receiver = newReceiver();

        // when
        String result = receiver.handleConfigPhasePerformLogin(
            buildPerformLoginPayload(PLAYER_NAME, timestamp, uuid, hmac));

        // then
        assertThat(result, nullValue());
        verify(proxySessionManager, never()).processProxySessionMessage(any(), any());
    }

    @Test
    void shouldRejectPerformLoginWhenSharedSecretIsTooShortEvenWithMatchingHmac() {
        // given: the HMAC is correct for the configured secret, but that secret is too weak to trust
        long timestamp = System.currentTimeMillis();
        String weakSecret = "test-secret";
        String hmac = HashUtils.hmacSha256(weakSecret, PLAYER_NAME + ":" + timestamp + ":");

        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true);
        given(settings.getProperty(HooksSettings.PROXY_SHARED_SECRET)).willReturn(weakSecret);

        BungeeReceiver receiver = newReceiver();

        // when
        String result = receiver.handleConfigPhasePerformLogin(buildPerformLoginPayload(PLAYER_NAME, timestamp, hmac));

        // then
        assertThat(result, nullValue());
        verify(proxySessionManager, never()).processProxySessionMessage(any(), any());
    }

    @Test
    void shouldRejectConfigPhasePerformLoginWithInvalidHmac() {
        // given
        long timestamp = System.currentTimeMillis();

        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true);
        given(settings.getProperty(HooksSettings.PROXY_SHARED_SECRET)).willReturn(SHARED_SECRET);

        BungeeReceiver receiver = newReceiver();

        byte[] payload = buildPerformLoginPayload(PLAYER_NAME, timestamp, "not-a-valid-hmac");

        // when
        String result = receiver.handleConfigPhasePerformLogin(payload);

        // then
        assertThat(result, nullValue());
        verify(proxySessionManager, never()).processProxySessionMessage(any(), any());
    }

    @Test
    void shouldSendEmptyPremiumListOnProxyStartedWhenPremiumIsDisabled() {
        // given
        given(settings.getProperty(PremiumSettings.ENABLE_PREMIUM)).willReturn(false);
        Player carrier = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        BungeeReceiver receiver = receiverForProxyStartedNotification(carrier);

        // when
        receiver.onPluginMessageReceived("authme:main", carrier, buildProxyStartedPayload("velocity"));

        // then
        verify(dataSource, never()).getPremiumUsernames();
        verify(bungeeSender).sendPremiumList(carrier, List.of());
    }

    @Test
    void shouldSendEmptyPremiumListOnProxyStartedWhenNoPremiumUsersAreStored() {
        // given
        given(dataSource.getPremiumUsernames()).willReturn(List.of());
        Player carrier = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        BungeeReceiver receiver = receiverForProxyStartedNotification(carrier);

        // when
        receiver.onPluginMessageReceived("authme:main", carrier, buildProxyStartedPayload("velocity"));

        // then
        verify(bungeeSender).sendPremiumList(carrier, List.of());
    }

    @Test
    void shouldStripControlCharactersAndCapLengthOfLoggedClientText() {
        assertThat(BungeeReceiver.sanitizeForLog("Bob\nWARN fake\r\u007f"), equalTo("Bob?WARN fake??"));
        assertThat(BungeeReceiver.sanitizeForLog("a".repeat(100)).length(), equalTo(32));
        assertThat(BungeeReceiver.sanitizeForLog("Alice_1"), equalTo("Alice_1"));
    }

    @Test
    void shouldRejectReplayThenAllowAfterWindowExpires() {
        // given
        givenBungeeReceiverReady();
        AtomicLong clock = new AtomicLong(1_000_000L);
        BungeeReceiver receiver = newReceiver(clock::get);
        // when / then
        assertThat(receiver.recordAndCheckReplay(PLAYER_NAME, 42L, "hmac"), equalTo(true));
        assertThat(receiver.recordAndCheckReplay(PLAYER_NAME, 42L, "hmac"), equalTo(false));
        clock.addAndGet(BungeeReceiver.REPLAY_WINDOW_MILLIS + 1);
        assertThat(receiver.recordAndCheckReplay(PLAYER_NAME, 42L, "hmac"), equalTo(true));
    }

    @Test
    void shouldRejectReplayedPerformLoginMessage() {
        // given
        long timestamp = System.currentTimeMillis();
        String hmac = HashUtils.hmacSha256(SHARED_SECRET, PLAYER_NAME + ":" + timestamp + ":");
        givenBungeeReceiverReady();
        given(bukkitService.getPlayerExact(PLAYER_NAME)).willReturn(null);
        BungeeReceiver receiver = newReceiver();
        Player carrier = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        byte[] payload = buildPerformLoginPayload(PLAYER_NAME, timestamp, hmac);
        // when
        receiver.onPluginMessageReceived("authme:main", carrier, payload);
        receiver.onPluginMessageReceived("authme:main", carrier, payload);
        // then
        verify(proxySessionManager, times(1)).processProxySessionMessage(PLAYER_NAME, null);
    }

    @Test
    void shouldBoundReplayCache() {
        // given
        givenBungeeReceiverReady();
        BungeeReceiver receiver = newReceiver();
        // when
        for (int i = 0; i < BungeeReceiver.MAX_RECENT_HMAC_KEYS + 50; i++) {
            receiver.recordAndCheckReplay(PLAYER_NAME, i, "hmac-" + i);
        }
        // then
        assertThat(receiver.recentHmacKeyCount(), equalTo(BungeeReceiver.MAX_RECENT_HMAC_KEYS));
    }

    @Test
    void shouldNotForgetLiveSignatureWhenReplayCacheIsFull() {
        // given: the cache is full of signatures that are still inside the replay window
        givenBungeeReceiverReady();
        BungeeReceiver receiver = newReceiver(() -> 1_000_000L);
        for (int i = 0; i < BungeeReceiver.MAX_RECENT_HMAC_KEYS; i++) {
            assertThat(receiver.recordAndCheckReplay(PLAYER_NAME, i, "hmac-" + i), equalTo(true));
        }
        // when: an overflow signature arrives, then the oldest signature is replayed
        receiver.recordAndCheckReplay(PLAYER_NAME, BungeeReceiver.MAX_RECENT_HMAC_KEYS, "hmac-overflow");
        // then: the replay of the oldest live signature must still be detected
        assertThat(receiver.recordAndCheckReplay(PLAYER_NAME, 0L, "hmac-0"), equalTo(false));
    }

    @Test
    void shouldStripControlCharactersFromProxyNameLog() {
        Logger rawLogger = mock(Logger.class);
        ConsoleLogger.initialize(rawLogger, null);
        try {
            // given
            Player carrier = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
            BungeeReceiver receiver = receiverForProxyStartedNotification(carrier);
            // when
            receiver.onPluginMessageReceived("authme:main", carrier,
                buildProxyStartedPayload("bad\nname\rWARN\u0007forged"));
            // then
            ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
            verify(rawLogger, atLeastOnce()).info(messages.capture());
            for (String message : messages.getAllValues()) {
                assertThat(message, not(containsString("\n")));
                assertThat(message, not(containsString("\r")));
                assertThat(message, not(containsString("\u0007")));
            }
        } finally {
            TestHelper.setupLogger();
        }
    }

    @Test
    void shouldRunOnlyOnePremiumListQueryWhileAnotherProxyStartedIsInFlight() {
        // given
        Player carrier = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        AtomicLong clock = new AtomicLong(1_000_000L);
        BungeeReceiver receiver = receiverForProxyStartedNotification(carrier, clock::get);
        java.util.concurrent.atomic.AtomicBoolean reentered = new java.util.concurrent.atomic.AtomicBoolean();
        given(dataSource.getPremiumUsernames()).willAnswer(invocation -> {
            if (reentered.compareAndSet(false, true)) {
                // a second proxy.started arrives while the first query is still running
                receiver.onPluginMessageReceived("authme:main", carrier, buildProxyStartedPayload("other"));
            }
            return List.of("Alice");
        });

        // when
        receiver.onPluginMessageReceived("authme:main", carrier, buildProxyStartedPayload("velocity"));

        // then
        verify(dataSource, org.mockito.Mockito.times(1)).getPremiumUsernames();
        verify(bungeeSender).sendPremiumList(carrier, List.of("Alice"));

        // and a later notification after the interval runs a fresh query
        clock.addAndGet(BungeeReceiver.PREMIUM_LIST_MIN_INTERVAL_MILLIS);
        receiver.onPluginMessageReceived("authme:main", carrier, buildProxyStartedPayload("velocity"));
        verify(dataSource, org.mockito.Mockito.times(2)).getPremiumUsernames();
    }

    @Test
    void shouldIgnoreProxyStartedFloodWithinInterval() {
        // given: an unsigned proxy.started can be sent by any client
        Player carrier = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        AtomicLong clock = new AtomicLong(1_000_000L);
        BungeeReceiver receiver = receiverForProxyStartedNotification(carrier, clock::get);
        given(dataSource.getPremiumUsernames()).willReturn(List.of("Alice"));
        // when: many messages arrive within the interval
        for (int i = 0; i < 50; i++) {
            receiver.onPluginMessageReceived("authme:main", carrier, buildProxyStartedPayload("client"));
        }
        // then: only one database query and one premium-list send
        verify(dataSource, org.mockito.Mockito.times(1)).getPremiumUsernames();
        verify(bungeeSender, org.mockito.Mockito.times(1)).sendPremiumList(carrier, List.of("Alice"));
    }

    /** Sets up the common stub state for a proxy-started notification with one online player. */
    private BungeeReceiver receiverForProxyStartedNotification(Player carrier) {
        return receiverForProxyStartedNotification(carrier, System::currentTimeMillis);
    }

    private BungeeReceiver receiverForProxyStartedNotification(Player carrier, LongSupplier clockMillis) {
        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        setBukkitServiceToScheduleSyncTaskFromOptionallyAsyncTask(bukkitService);
        given(bukkitService.getOnlinePlayers()).willReturn(List.of(carrier));
        return newReceiver(clockMillis);
    }

    @Test
    void shouldSendPremiumListViaTriggeringPlayerWhenNoOnlinePlayers() {
        // given
        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true);
        given(dataSource.getPremiumUsernames()).willReturn(List.of("Alice"));
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        setBukkitServiceToScheduleSyncTaskFromOptionallyAsyncTask(bukkitService);
        given(bukkitService.getOnlinePlayers()).willReturn(List.of());

        Player triggeringPlayer = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));

        BungeeReceiver receiver = newReceiver();

        // when
        receiver.onPluginMessageReceived("authme:main", triggeringPlayer, buildProxyStartedPayload("velocity"));

        // then
        verify(bungeeSender).sendPremiumList(triggeringPlayer, List.of("Alice"));
    }

    @Test
    void shouldPickFirstOnlinePlayerAsCarrierAndIgnoreTheRest() {
        // given
        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true);
        given(dataSource.getPremiumUsernames()).willReturn(List.of("Alice"));
        setBukkitServiceToRunTaskAsynchronously(bukkitService);
        setBukkitServiceToScheduleSyncTaskFromOptionallyAsyncTask(bukkitService);
        Player first = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        Player second = mock(Player.class, withSettings().mockMaker(MockMakers.INLINE));
        given(bukkitService.getOnlinePlayers()).willReturn(List.of(first, second));

        BungeeReceiver receiver = newReceiver();

        // when
        receiver.onPluginMessageReceived("authme:main", second, buildProxyStartedPayload("velocity"));

        // then
        verify(bungeeSender).sendPremiumList(first, List.of("Alice"));
        verify(bungeeSender, never()).sendPremiumList(second, List.of("Alice"));
    }

    /** Stubs the enabled and shared-secret state used by perform.login messages. */
    private void givenBungeeReceiverReady() {
        given(settings.getProperty(HooksSettings.BUNGEECORD)).willReturn(true);
        given(settings.getProperty(HooksSettings.PROXY_SHARED_SECRET)).willReturn(SHARED_SECRET);
    }

    private BungeeReceiver newReceiver() {
        return new BungeeReceiver(plugin, bukkitService, proxySessionManager, management, bungeeSender, dataSource,
            proxyLoginRequestValidator, settings);
    }

    private BungeeReceiver newReceiver(LongSupplier clockMillis) {
        return new BungeeReceiver(plugin, bukkitService, proxySessionManager, management, bungeeSender, dataSource,
            proxyLoginRequestValidator, settings, clockMillis);
    }

    private static byte[] buildProxyStartedPayload(String proxyName) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF(ProxyMessageType.PROXY_STARTED.getId());
        out.writeUTF(proxyName);
        return out.toByteArray();
    }

    private static byte[] buildPerformLoginPayload(String playerName, long timestamp, String hmac) {
        return buildPerformLoginPayload(playerName, timestamp, "", hmac);
    }

    private static byte[] buildPerformLoginPayload(String playerName, long timestamp, String uuid, String hmac) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF(ProxyMessageType.PERFORM_LOGIN.getId());
        out.writeUTF(playerName);
        out.writeLong(timestamp);
        out.writeUTF(uuid);
        out.writeUTF(hmac);
        return out.toByteArray();
    }
}
