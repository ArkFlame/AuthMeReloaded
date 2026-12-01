package fr.xephi.authme.data.limbo.persistence;

import com.google.gson.Gson;
import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.limbo.LimboPlayer;
import fr.xephi.authme.service.BukkitService;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;
import java.util.logging.Logger;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Focused tests for corrupt vehicle data in {@link LimboPlayerDeserializer}. */
@ExtendWith(MockitoExtension.class)
class LimboPlayerDeserializerTest {

    @Mock
    private BukkitService bukkitService;

    private Gson gson;
    private Logger logger;

    @BeforeEach
    void setUp() {
        logger = TestHelper.setupLogger();
        ReflectionTestUtils.setField(LimboPlayerDeserializer.class, null,
            "lastInvalidVehicleWarning", Long.MIN_VALUE);
        gson = LimboPersistenceHandler.createGson(bukkitService);
    }

    private static String vehicleJson(String uuid, String type) {
        return "{\"vehicle-uuid\":\"" + uuid + "\",\"vehicle-type\":\"" + type + "\"}";
    }

    @Test
    void shouldKeepSafeDefaultsForCorruptVehicle() {
        LimboPlayer limbo = gson.fromJson(
            vehicleJson("not-a-uuid", "NOT_A_TYPE"), LimboPlayer.class);

        assertThat(limbo.getVehicleUuid(), nullValue());
        assertThat(limbo.getVehicleType(), nullValue());

        ArgumentCaptor<String> warning = ArgumentCaptor.forClass(String.class);
        verify(logger, times(1)).warning(warning.capture());
        assertThat(warning.getValue(), containsString("not-a-uuid"));
        assertThat(warning.getValue(), containsString("NOT_A_TYPE"));
        assertThat(warning.getValue(), containsString("vehicle"));
    }

    @Test
    void shouldThrottleRepeatedCorruptVehicleWarnings() {
        ReflectionTestUtils.setField(LimboPlayerDeserializer.class, null,
            "lastInvalidVehicleWarning", System.nanoTime());

        gson.fromJson(vehicleJson("bad-uuid", "BAD_TYPE"), LimboPlayer.class);

        verify(logger, never()).warning(anyString());
    }

    @Test
    void shouldDeserializeValidVehicle() {
        UUID uuid = UUID.randomUUID();
        LimboPlayer limbo = gson.fromJson(
            vehicleJson(uuid.toString(), EntityType.HORSE.name()), LimboPlayer.class);

        assertThat(limbo.getVehicleUuid(), equalTo(uuid));
        assertThat(limbo.getVehicleType(), equalTo(EntityType.HORSE));
        verify(logger, never()).warning(anyString());
    }
}
