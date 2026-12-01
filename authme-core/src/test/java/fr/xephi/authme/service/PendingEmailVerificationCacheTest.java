package fr.xephi.authme.service;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link PendingEmailVerificationCache}. The clock is injected so the sweep throttle
 * is verified without sleeping.
 */
class PendingEmailVerificationCacheTest {

    @Test
    void shouldNotRescanExpiredEntriesInsideSweepInterval() {
        // given
        AtomicLong now = new AtomicLong(0);
        ExpiringPendingCache<PendingEmailVerificationCache.PendingEntry> cache =
            new ExpiringPendingCache<>(PendingEmailVerificationCache.TTL_MS, now::get);
        PendingEmailVerificationCache verificationCache =
            new PendingEmailVerificationCache(cache, now::get);

        cache.put("stale", new PendingEmailVerificationCache.PendingEntry("a@b.c", "1"));
        now.set(PendingEmailVerificationCache.TTL_MS + 1);

        // when: the first add sweeps the stale entry
        verificationCache.addPending("fresh1", "x@y.z", "2");
        assertThat(cache.size(), equalTo(1));

        cache.put("stale2", new PendingEmailVerificationCache.PendingEntry("d@e.f", "3"));
        now.set(PendingEmailVerificationCache.TTL_MS + 2);

        // then: a second add inside the interval must not run another full scan
        verificationCache.addPending("fresh2", "g@h.i", "4");
        assertThat(cache.size(), equalTo(3));
    }
}
