package fr.xephi.authme.data.auth;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;

/**
 * Test for {@link PlayerCache}.
 */
class PlayerCacheTest {

    @Test
    void shouldKeepNewerEntryWhenRemovingReplacedAuth() {
        // given
        PlayerCache playerCache = new PlayerCache();
        PlayerAuth stale = PlayerAuth.builder().name("bobby").build();
        PlayerAuth newer = PlayerAuth.builder().name("bobby").build();
        playerCache.updatePlayer(newer);

        // when
        boolean removed = playerCache.removePlayerIfNotReplaced("Bobby", stale);

        // then
        assertThat(removed, equalTo(false));
        assertThat(playerCache.getAuth("bobby"), sameInstance(newer));
    }

    @Test
    void shouldRemoveOwnEntryOrReportAbsentEntryAsOwned() {
        // given
        PlayerCache playerCache = new PlayerCache();
        PlayerAuth own = PlayerAuth.builder().name("bobby").build();
        playerCache.updatePlayer(own);

        // when / then
        assertThat(playerCache.removePlayerIfNotReplaced("bobby", own), equalTo(true));
        assertThat(playerCache.getAuth("bobby"), nullValue());
        assertThat(playerCache.removePlayerIfNotReplaced("bobby", own), equalTo(true));
    }

    @Test
    void shouldNotAuthenticatePlayerWhenRefreshingAbsentEntry() {
        // given
        PlayerCache playerCache = new PlayerCache();
        PlayerAuth auth = PlayerAuth.builder().name("bobby").build();

        // when
        playerCache.updatePlayerIfPresent(auth);

        // then
        assertThat(playerCache.isAuthenticated("Bobby"), equalTo(false));
    }

    @Test
    void shouldReplaceCachedEntryOfAuthenticatedPlayer() {
        // given
        PlayerCache playerCache = new PlayerCache();
        playerCache.updatePlayer(PlayerAuth.builder().name("bobby").build());
        PlayerAuth refreshedAuth = PlayerAuth.builder().name("bobby").email("bobby@example.org").build();

        // when
        playerCache.updatePlayerIfPresent(refreshedAuth);

        // then
        assertThat(playerCache.getAuth("Bobby"), sameInstance(refreshedAuth));
    }

    @Test
    void shouldBoundCacheSizeAndKeepRecentEntries() {
        PlayerCache playerCache = new PlayerCache(2);
        for (int i = 0; i < 6; ++i) {
            playerCache.updatePlayer(PlayerAuth.builder().name("player" + i).build());
        }

        assertThat(playerCache.getLogged(), lessThanOrEqualTo(2));
        assertThat(playerCache.getCache().size(), lessThanOrEqualTo(2));
        assertThat(playerCache.getAuth("PLAYER5"), notNullValue());
    }

    @Test
    void shouldServeUpdatedValuesWithoutMutatingPreviousReference() {
        // given
        PlayerCache playerCache = new PlayerCache();
        PlayerAuth original = PlayerAuth.builder().name("bobby").email("old@example.org").build();
        playerCache.updatePlayer(original);
        PlayerAuth served = playerCache.getAuth("Bobby");

        // when a writer publishes a copy instead of mutating the cached instance
        PlayerAuth updated = served.copy();
        updated.setEmail("new@example.org");
        playerCache.updatePlayerIfPresent(updated);

        // then
        assertThat(playerCache.getAuth("bobby").getEmail(), equalTo("new@example.org"));
        assertThat(original.getEmail(), equalTo("old@example.org"));
        assertThat(served.getEmail(), equalTo("old@example.org"));
    }

    @Test
    void shouldRemovePlayerIgnoringCase() {
        PlayerCache playerCache = new PlayerCache();
        playerCache.updatePlayer(PlayerAuth.builder().name("bobby").build());

        playerCache.removePlayer("BOBBY");

        assertThat(playerCache.isAuthenticated("bobby"), equalTo(false));
        assertThat(playerCache.getAuth("Bobby"), nullValue());
    }
}
