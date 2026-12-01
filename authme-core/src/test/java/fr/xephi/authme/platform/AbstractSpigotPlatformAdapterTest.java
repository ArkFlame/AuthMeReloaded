package fr.xephi.authme.platform;

import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.listener.AdvancedShulkerFixListener;
import fr.xephi.authme.listener.BlockListener;
import fr.xephi.authme.listener.DoubleLoginFixListener;
import fr.xephi.authme.listener.EntityAirChangeListener;
import fr.xephi.authme.listener.EntityListener;
import fr.xephi.authme.listener.EntityPickupItemListener;
import fr.xephi.authme.listener.LegacyPlayerLoginListener;
import fr.xephi.authme.listener.LegacyPlayerPickupItemListener;
import fr.xephi.authme.listener.LegacyPlayerSpawnLocationListener;
import fr.xephi.authme.listener.LoginLocationFixListener;
import fr.xephi.authme.listener.PlayerListener;
import fr.xephi.authme.listener.PlayerSwapHandItemsListener;
import fr.xephi.authme.listener.ServerListener;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.PendingPremiumCache;
import fr.xephi.authme.service.PremiumLoginVerifier;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbstractSpigotPlatformAdapterTest {

    @Test
    void shouldUseBedSpawnLocationByDefault() {
        AbstractSpigotPlatformAdapter adapter = new CapabilityControlledAdapter(Collections.emptySet());
        Player player = mock(Player.class);
        World world = mock(World.class);
        Location bedSpawn = new Location(world, 10.0, 64.0, -2.0);
        given(player.getBedSpawnLocation()).willReturn(bedSpawn);

        Location result = adapter.getPlayerRespawnLocation(player);

        assertThat(result, equalTo(bedSpawn));
    }

    @Test
    void shouldCreatePacketInterceptionAdapterLazilyAndReuseIt() {
        TrackingPacketInterceptionAdapter packetInterceptionAdapter = new TrackingPacketInterceptionAdapter();
        TestSpigotPlatformAdapter adapter = new TestSpigotPlatformAdapter(packetInterceptionAdapter);
        PlayerCache playerCache = mock(PlayerCache.class);
        DataSource dataSource = mock(DataSource.class);
        Player player = mock(Player.class);

        adapter.sendBlankInventoryPacket(player);
        adapter.unregisterInventoryProtection();
        adapter.unregisterTabCompleteBlock();

        assertThat(adapter.createPacketInterceptionAdapterCalls, is(0));
        verifyNoInteractions(playerCache, dataSource);

        adapter.registerInventoryProtection(playerCache, dataSource);
        adapter.sendBlankInventoryPacket(player);
        adapter.registerTabCompleteBlock(playerCache);
        adapter.unregisterInventoryProtection();
        adapter.unregisterTabCompleteBlock();

        assertThat(adapter.createPacketInterceptionAdapterCalls, is(1));
        assertThat(packetInterceptionAdapter.inventoryProtectionRegistrations, is(1));
        assertThat(packetInterceptionAdapter.blankInventoryPacketsSent, is(1));
        assertThat(packetInterceptionAdapter.tabCompleteRegistrations, is(1));
        assertThat(packetInterceptionAdapter.inventoryProtectionUnregistrations, is(1));
        assertThat(packetInterceptionAdapter.tabCompleteUnregistrations, is(1));
    }

    @Test
    void shouldCreatePacketInterceptionAdapterOnlyOnceUnderConcurrentRegistration() throws Exception {
        AtomicInteger createCalls = new AtomicInteger();
        CountDownLatch firstCreateEntered = new CountDownLatch(1);
        CountDownLatch releaseFirstCreate = new CountDownLatch(1);
        PacketInterceptionAdapter noOpAdapter = mock(PacketInterceptionAdapter.class);
        AbstractSpigotPlatformAdapter adapter = new AbstractSpigotPlatformAdapter() {
            @Override
            public String getPlatformName() {
                return "test-concurrent";
            }

            @Override
            protected PacketInterceptionAdapter createPacketInterceptionAdapter() {
                if (createCalls.incrementAndGet() == 1) {
                    firstCreateEntered.countDown();
                    try {
                        releaseFirstCreate.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return noOpAdapter;
            }
        };
        PlayerCache playerCache = mock(PlayerCache.class);
        DataSource dataSource = mock(DataSource.class);
        CountDownLatch secondFinished = new CountDownLatch(1);

        Thread first = new Thread(() -> adapter.registerInventoryProtection(playerCache, dataSource));
        Thread second = new Thread(() -> {
            adapter.registerInventoryProtection(playerCache, dataSource);
            secondFinished.countDown();
        });
        first.start();
        try {
            assertTrue(firstCreateEntered.await(5, TimeUnit.SECONDS), "first creation never started");
            second.start();

            // The second registration must wait for the in-progress creation instead of building its own adapter.
            assertFalse(secondFinished.await(500, TimeUnit.MILLISECONDS),
                "second registration did not wait for the ongoing creation");
            assertThat(createCalls.get(), is(1));
        } finally {
            releaseFirstCreate.countDown();
        }
        first.join(5000);
        second.join(5000);
        assertThat(createCalls.get(), is(1));
    }

    // --- Listener selection matrix tests ---

    @ParameterizedTest
    @MethodSource("listenerMatrixParams")
    void shouldSelectListenersForCapabilities(Set<String> capabilities,
                                              List<Class<? extends Listener>> expected,
                                              List<Class<? extends Listener>> absent) {
        AbstractSpigotPlatformAdapter adapter = new CapabilityControlledAdapter(capabilities);
        List<Class<? extends Listener>> listeners = adapter.getListeners();

        assertThat(listeners, containsInAnyOrder(expected.toArray(new Class<?>[0])));
        for (Class<? extends Listener> listener : absent) {
            assertThat(listeners, not(hasItem(listener)));
        }
    }

    private static Stream<Arguments> listenerMatrixParams() {
        // 1.8: no optional API classes available
        // 1.9-1.10: spawn-location + swap-hand available, but not air-change or modern pickup
        List<Class<? extends Listener>> listeners19 = new ArrayList<>(baseListeners());
        listeners19.add(LegacyPlayerSpawnLocationListener.class);
        listeners19.add(PlayerSwapHandItemsListener.class);

        // 1.11: adds air-change on top of the 1.9 set
        List<Class<? extends Listener>> listeners111 = new ArrayList<>(listeners19);
        listeners111.add(EntityAirChangeListener.class);

        // 1.12+: all optional APIs available -> modern pickup replaces legacy
        List<Class<? extends Listener>> listeners112 = new ArrayList<>(listeners111);
        listeners112.remove(LegacyPlayerPickupItemListener.class);
        listeners112.add(EntityPickupItemListener.class);

        // Edge: modern pickup only (no other optional APIs) replaces the legacy pickup listener
        List<Class<? extends Listener>> listenersPickupOnly = new ArrayList<>(baseListeners());
        listenersPickupOnly.remove(LegacyPlayerPickupItemListener.class);
        listenersPickupOnly.add(EntityPickupItemListener.class);

        // 1.13+: PlayerCommandSendEvent omits the 1.8-only shulker fix
        List<Class<? extends Listener>> listenersCommandSend = new ArrayList<>(baseListeners());
        listenersCommandSend.remove(AdvancedShulkerFixListener.class);

        return Stream.of(
            Arguments.of(capsFor(), baseListeners(), Arrays.asList(
                LegacyPlayerSpawnLocationListener.class, PlayerSwapHandItemsListener.class,
                EntityAirChangeListener.class, EntityPickupItemListener.class)),
            Arguments.of(capsFor(
                "org.spigotmc.event.player.PlayerSpawnLocationEvent",
                "org.bukkit.event.player.PlayerSwapHandItemsEvent"), listeners19,
                Arrays.asList(EntityAirChangeListener.class, EntityPickupItemListener.class)),
            Arguments.of(capsFor(
                "org.spigotmc.event.player.PlayerSpawnLocationEvent",
                "org.bukkit.event.player.PlayerSwapHandItemsEvent",
                "org.bukkit.event.entity.EntityAirChangeEvent"), listeners111,
                Collections.singletonList(EntityPickupItemListener.class)),
            Arguments.of(capsFor(
                "org.spigotmc.event.player.PlayerSpawnLocationEvent",
                "org.bukkit.event.player.PlayerSwapHandItemsEvent",
                "org.bukkit.event.entity.EntityAirChangeEvent",
                "org.bukkit.event.entity.EntityPickupItemEvent"), listeners112,
                Collections.singletonList(LegacyPlayerPickupItemListener.class)),
            Arguments.of(capsFor("org.bukkit.event.entity.EntityPickupItemEvent"), listenersPickupOnly,
                Collections.emptyList()),
            Arguments.of(capsFor("org.bukkit.event.player.PlayerCommandSendEvent"), listenersCommandSend,
                Collections.emptyList()));
    }

    private static List<Class<? extends Listener>> baseListeners() {
        return Arrays.asList(
            PlayerListener.class,
            BlockListener.class,
            EntityListener.class,
            ServerListener.class,
            DoubleLoginFixListener.class,
            LoginLocationFixListener.class,
            AdvancedShulkerFixListener.class,
            LegacyPlayerLoginListener.class,
            LegacyPlayerPickupItemListener.class);
    }

    private static Set<String> capsFor(String... classNames) {
        return new HashSet<>(Arrays.asList(classNames));
    }

    private static final class CapabilityControlledAdapter extends AbstractSpigotPlatformAdapter {
        private final Set<String> available;

        CapabilityControlledAdapter(Set<String> available) {
            this.available = new HashSet<>(available);
        }

        @Override
        public String getPlatformName() {
            return "test-capability";
        }

        @Override
        protected boolean isClassAvailable(String className) {
            return available.contains(className);
        }
    }

    private static final class TestSpigotPlatformAdapter extends AbstractSpigotPlatformAdapter {

        private final PacketInterceptionAdapter packetInterceptionAdapter;
        private int createPacketInterceptionAdapterCalls;

        private TestSpigotPlatformAdapter(PacketInterceptionAdapter packetInterceptionAdapter) {
            this.packetInterceptionAdapter = packetInterceptionAdapter;
        }

        @Override
        public String getPlatformName() {
            return "test";
        }

        @Override
        protected PacketInterceptionAdapter createPacketInterceptionAdapter() {
            createPacketInterceptionAdapterCalls++;
            return packetInterceptionAdapter;
        }
    }

    private static final class TrackingPacketInterceptionAdapter implements PacketInterceptionAdapter {

        private int inventoryProtectionRegistrations;
        private int inventoryProtectionUnregistrations;
        private int blankInventoryPacketsSent;
        private int tabCompleteRegistrations;
        private int tabCompleteUnregistrations;

        @Override
        public void registerInventoryProtection(PlayerCache playerCache, DataSource dataSource) {
            inventoryProtectionRegistrations++;
        }

        @Override
        public void unregisterInventoryProtection() {
            inventoryProtectionUnregistrations++;
        }

        @Override
        public void sendBlankInventoryPacket(Player player) {
            blankInventoryPacketsSent++;
        }

        @Override
        public void registerTabCompleteBlock(PlayerCache playerCache) {
            tabCompleteRegistrations++;
        }

        @Override
        public void unregisterTabCompleteBlock() {
            tabCompleteUnregistrations++;
        }

        @Override
        public void registerPremiumVerification(DataSource dataSource, PremiumLoginVerifier verifier,
                                                PendingPremiumCache pendingPremiumCache, BukkitService bukkitService) {
        }

        @Override
        public void unregisterPremiumVerification() {
        }
    }
}
