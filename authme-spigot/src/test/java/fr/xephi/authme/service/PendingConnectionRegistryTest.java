package fr.xephi.authme.service;

import io.papermc.paper.connection.PlayerConnection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Test for {@link PendingConnectionRegistry}.
 */
public class PendingConnectionRegistryTest {

    private static final long TTL = 30_000L;

    private PendingConnectionRegistry registry;

    @BeforeEach
    public void setUpRegistry() {
        registry = new PendingConnectionRegistry();
    }

    @Test
    public void shouldGrantClaimForFreeName() {
        PlayerConnection connection = newConnection(50_000);

        assertThat(registry.tryClaim("Bobby", connection, TTL), is(true));
        assertThat(registry.holdsClaim("Bobby", connection), is(true));
    }

    @Test
    public void shouldMatchClaimCaseInsensitively() {
        PlayerConnection connection = claim("Bobby", 50_000, TTL);

        assertThat(registry.holdsClaim("bOBBy", connection), is(true));
        assertThat(registry.tryClaim("BOBBY", newConnection(50_001), TTL), is(false));
    }

    @Test
    public void shouldRefuseSecondLiveConnectionWithSameName() {
        PlayerConnection first = claim("Bobby", 50_000, TTL);
        PlayerConnection second = newConnection(50_001);

        assertThat(registry.tryClaim("Bobby", second, TTL), is(false));
        assertThat(registry.holdsClaim("Bobby", second), is(false));
        assertThat(registry.holdsClaim("Bobby", first), is(true));
    }

    @Test
    public void shouldReportNameClaimedByAnotherLiveConnection() {
        PlayerConnection holder = claim("Bobby", 50_000, TTL);
        PlayerConnection other = newConnection(50_001);

        assertThat(registry.isClaimedByOtherConnection("Bobby", other), is(true));
        assertThat(registry.isClaimedByOtherConnection("Bobby", holder), is(false));
    }

    @Test
    public void shouldNotReportStaleOrMissingClaimAsHeldByAnotherConnection() {
        PlayerConnection other = newConnection(50_001);

        assertThat(registry.isClaimedByOtherConnection("Bobby", other), is(false));

        PlayerConnection gone = claim("Bobby", 50_000, TTL);
        given(gone.isConnected()).willReturn(false);
        assertThat(registry.isClaimedByOtherConnection("Bobby", other), is(false));

        registry.tryClaim("Alice", newConnection(50_002), -1L);
        assertThat(registry.isClaimedByOtherConnection("Alice", other), is(false));
    }

    @Test
    public void shouldAllowSameConnectionToRenewItsClaim() {
        PlayerConnection connection = claim("Bobby", 50_000, TTL);

        assertThat(registry.tryClaim("Bobby", connection, TTL), is(true));
    }

    @Test
    public void shouldTakeOverClaimOfDisconnectedConnection() {
        PlayerConnection gone = claim("Bobby", 50_000, TTL);
        given(gone.isConnected()).willReturn(false);

        assertThat(registry.tryClaim("Bobby", newConnection(50_001), TTL), is(true));
    }

    @Test
    public void shouldTakeOverExpiredClaim() {
        registry.tryClaim("Bobby", newConnection(50_000), -1L);

        assertThat(registry.tryClaim("Bobby", newConnection(50_001), TTL), is(true));
    }

    @Test
    public void shouldNotConsiderExpiredClaimAsHeld() {
        PlayerConnection connection = claim("Bobby", 50_000, -1L);

        assertThat(registry.holdsClaim("Bobby", connection), is(false));
    }

    @Test
    public void shouldPruneExpiredClaimWhenAnotherNameIsClaimed() {
        registry.tryClaim("Bobby", newConnection(50_000), -1L);
        assertThat(registry.claimCount(), is(1));

        registry.tryClaim("Alice", newConnection(50_001), TTL);

        assertThat(registry.claimCount(), is(1));
    }

    @Test
    public void shouldKeepActiveClaimsWhenPruning() {
        registry.tryClaim("Bobby", newConnection(50_000), TTL);
        registry.tryClaim("Alice", newConnection(50_001), TTL);

        registry.tryClaim("Carol", newConnection(50_002), TTL);

        assertThat(registry.claimCount(), is(3));
    }

    @Test
    public void shouldReleaseClaim() {
        PlayerConnection connection = claim("Bobby", 50_000, TTL);

        registry.release("Bobby");

        assertThat(registry.holdsClaim("Bobby", connection), is(false));
        assertThat(registry.tryClaim("Bobby", newConnection(50_001), TTL), is(true));
    }

    @Test
    public void shouldKeepClaimOfLiveConnectionWhenAnotherOneCloses() {
        PlayerConnection holder = claim("Bobby", 50_000, TTL);

        // The refused duplicate connection closes and triggers the same close event
        registry.releaseIfStale("Bobby");

        assertThat(registry.holdsClaim("Bobby", holder), is(true));
        assertThat(registry.tryClaim("Bobby", newConnection(50_001), TTL), is(false));
    }

    @Test
    public void shouldReleaseClaimOfClosedConnection() {
        PlayerConnection holder = claim("Bobby", 50_000, TTL);
        given(holder.isConnected()).willReturn(false);

        registry.releaseIfStale("Bobby");

        assertThat(registry.tryClaim("Bobby", newConnection(50_001), TTL), is(true));
    }

    @Test
    public void shouldHandleUnknownNameOnRelease() {
        registry.release("Bobby");
        registry.releaseIfStale("Bobby");

        assertThat(registry.holdsClaim("Bobby", newConnection(50_000)), is(false));
    }


    @Test
    public void shouldTreatConnectionsWithoutAddressAsDistinct() {
        PlayerConnection first = mock(PlayerConnection.class);
        given(first.getAddress()).willReturn(null);
        given(first.isConnected()).willReturn(true);
        PlayerConnection second = mock(PlayerConnection.class);
        given(second.getAddress()).willReturn(null);
        given(second.isConnected()).willReturn(true);

        assertThat(registry.tryClaim("Bobby", first, TTL), is(true));
        assertThat(registry.tryClaim("Bobby", second, TTL), is(false));
        assertThat(registry.holdsClaim("Bobby", first), is(true));
    }

    @Test
    public void shouldPruneAtMostTheBoundOfExpiredClaimsPerJoin() throws ReflectiveOperationException {
        int total = PendingConnectionRegistry.MAX_PRUNED_PER_CLAIM * 2;
        for (int index = 0; index < total; index++) {
            seedExpiredClaim("Expired" + index, newConnection(50_000 + index));
        }
        assertThat(registry.claimCount(), is(total));

        registry.tryClaim("Newcomer", newConnection(60_000), TTL);

        assertThat(registry.claimCount(), is(total - PendingConnectionRegistry.MAX_PRUNED_PER_CLAIM + 1));
    }

    /** Seeds an already expired claim directly, bypassing the bounded prune in {@code tryClaim}. */
    private void seedExpiredClaim(String name, PlayerConnection connection) throws ReflectiveOperationException {
        Class<?> claimClass = Class.forName(PendingConnectionRegistry.class.getName() + "$Claim");
        java.lang.reflect.Constructor<?> constructor =
            claimClass.getDeclaredConstructor(String.class, PlayerConnection.class, long.class);
        constructor.setAccessible(true);
        Object claim = constructor.newInstance(name, connection, 0L);
        java.lang.reflect.Field claimsField = PendingConnectionRegistry.class.getDeclaredField("claims");
        claimsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> claims = (java.util.Map<String, Object>) claimsField.get(registry);
        claims.put(name.toLowerCase(java.util.Locale.ROOT), claim);
    }

    private PlayerConnection claim(String name, int port, long ttl) {
        PlayerConnection connection = newConnection(port);
        registry.tryClaim(name, connection, ttl);
        return connection;
    }

    private static PlayerConnection newConnection(int port) {
        PlayerConnection connection = mock(PlayerConnection.class);
        given(connection.getAddress()).willReturn(new InetSocketAddress("127.0.0.1", port));
        given(connection.isConnected()).willReturn(true);
        return connection;
    }
}
