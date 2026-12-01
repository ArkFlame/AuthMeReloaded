package fr.xephi.authme.data.limbo;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertThrows;
/**
 * Test for {@link LimboPlayer}.
 */
class LimboPlayerTest {
    @Test
    void shouldKeepImmutableGroupSnapshot() {
        // given
        List<UserGroup> groups = new ArrayList<>();
        groups.add(new UserGroup("members"));
        // when
        LimboPlayer limbo = new LimboPlayer(null, false, groups, false, 0.2f, 0.1f);
        groups.clear();
        // then
        assertThat(limbo.getGroups(), hasSize(1));
        assertThrows(UnsupportedOperationException.class, () -> limbo.getGroups().clear());
    }
    @Test
    void shouldKeepImmutableEnderPearlSnapshot() {
        // given
        LimboPlayer limbo = new LimboPlayer(null, false, Collections.emptyList(), false, 0.2f, 0.1f);
        limbo.setEnderPearls(Collections.singletonList(
            new EnderPearlRestoreData(UUID.randomUUID(), null, null)));
        // then
        assertThrows(UnsupportedOperationException.class, () -> limbo.getEnderPearls().clear());
        assertThrows(UnsupportedOperationException.class, () -> limbo.getEnderPearlUuids().clear());
    }

    @Test
    void shouldReturnDefensiveLocationCopy() {
        Location loc = new Location(null, 1.0, 2.0, 3.0, 10.0f, 20.0f);
        LimboPlayer limbo = new LimboPlayer(loc, false, Collections.emptyList(), false, 0.2f, 0.1f);

        Location returned = limbo.getLocation();
        returned.setX(99.0);

        assertThat(limbo.getLocation().getX(), equalTo(1.0));
        assertThat(loc.getX(), equalTo(1.0));
    }

    @Test
    void shouldReportEmptyEnderPearlsWithoutCopying() {
        LimboPlayer limbo = new LimboPlayer(null, false, Collections.emptyList(), false, 0.2f, 0.1f);
        assertThat(limbo.isEnderPearlsEmpty(), equalTo(true));
        limbo.setEnderPearls(Collections.singletonList(
            new EnderPearlRestoreData(UUID.randomUUID(), null, null)));
        assertThat(limbo.isEnderPearlsEmpty(), equalTo(false));
    }
}
