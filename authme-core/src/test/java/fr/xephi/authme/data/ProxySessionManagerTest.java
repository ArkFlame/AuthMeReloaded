package fr.xephi.authme.data;

import com.google.common.base.Ticker;
import com.google.common.cache.CacheBuilder;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.nullValue;

/**
 * Test for {@link ProxySessionManager}.
 */
class ProxySessionManagerTest {

    @Test
    void shouldConsumeLoginRequestOnlyOnce() {
        // given
        ProxySessionManager manager = new ProxySessionManager();
        UUID premiumUuid = UUID.randomUUID();
        manager.processProxySessionMessage("Bobby", premiumUuid);

        // when
        ProxySessionManager.ProxyLoginRequest first = manager.consumeLoginRequest("BOBBY");
        ProxySessionManager.ProxyLoginRequest second = manager.consumeLoginRequest("bobby");

        // then
        assertThat(first.playerName(), equalTo("bobby"));
        assertThat(first.verifiedPremiumUuid(), equalTo(premiumUuid));
        assertThat(second, nullValue());
    }

    @Test
    void shouldRemoveLoginRequest() {
        // given
        ProxySessionManager manager = new ProxySessionManager();
        manager.processProxySessionMessage("Bobby");

        // when
        manager.removeLoginRequest("bobby");

        // then
        assertThat(manager.shouldResumeSession("Bobby"), equalTo(false));
        assertThat(manager.consumeLoginRequest("Bobby"), nullValue());
    }

    @Test
    void shouldBoundNumberOfActiveSessions() {
        ProxySessionManager manager = new ProxySessionManager(CacheBuilder.newBuilder().maximumSize(2).build());
        for (int i = 0; i < 6; ++i) {
            manager.processProxySessionMessage("player" + i);
        }

        int stillActive = 0;
        for (int i = 0; i < 6; ++i) {
            if (manager.shouldResumeSession("player" + i)) {
                ++stillActive;
            }
        }
        assertThat(stillActive, lessThanOrEqualTo(2));
        assertThat(manager.shouldResumeSession("PLAYER5"), equalTo(true));
    }

    @Test
    void shouldDropExpiredSessionsOnCleanupAndAccess() {
        AtomicLong nanos = new AtomicLong();
        Ticker ticker = new Ticker() {
            @Override
            public long read() {
                return nanos.get();
            }
        };
        ProxySessionManager manager = new ProxySessionManager(CacheBuilder.newBuilder()
            .ticker(ticker)
            .expireAfterWrite(15, TimeUnit.SECONDS)
            .build());
        manager.processProxySessionMessage("Bobby");
        assertThat(manager.shouldResumeSession("BOBBY"), equalTo(true));

        nanos.set(TimeUnit.SECONDS.toNanos(16));
        assertThat(manager.shouldResumeSession("bobby"), equalTo(false)); // expired on access

        manager.processProxySessionMessage("Alice");
        nanos.set(TimeUnit.SECONDS.toNanos(32));
        manager.performCleanup();
        assertThat(manager.activeSessionCount(), equalTo(0));
        assertThat(manager.shouldResumeSession("ALICE"), equalTo(false));
    }
}
