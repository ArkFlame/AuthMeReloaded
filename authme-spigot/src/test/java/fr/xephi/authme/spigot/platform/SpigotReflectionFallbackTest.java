package fr.xephi.authme.spigot.platform;

import fr.xephi.authme.platform.Spigot121PlatformAdapter;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** Verifies that the diagnostics addition on core reflection sites keeps concrete Spigot fallbacks intact. */
class SpigotReflectionFallbackTest {

    @Test
    void spawnRadiusStillFallsBackToZeroWhenGameRuleProbeFails() {
        World world = mock(World.class);
        given(world.getGameRuleValue("spawnRadius")).willThrow(new IllegalStateException("no gamerule"));

        assertThat(new Spigot121PlatformAdapter().getSpawnRadius(world), is(0));
    }
}
