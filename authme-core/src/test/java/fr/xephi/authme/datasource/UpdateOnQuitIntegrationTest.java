package fr.xephi.authme.datasource;

import com.zaxxer.hikari.HikariDataSource;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.settings.Settings;
import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Test for the batched quit update against the shared H2-backed SQL data source.
 */
class UpdateOnQuitIntegrationTest extends AbstractH2DataSourceIntegrationTest {

    @Override
    protected DataSource createDataSource(Settings settings, HikariDataSource hikariSource) {
        return SqlDataSourceTestUtil.createMySql(settings, hikariSource);
    }

    @Test
    void shouldWriteAllQuitState() {
        DataSource dataSource = getDataSource("salt");
        dataSource.setLogged("Bobby");
        dataSource.grantSession("Bobby");
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        PlayerAuth auth = PlayerAuth.builder().name("bobby").realName("BOBBY")
            .lastIp("203.0.113.5").lastLogin(1234L).build();
        auth.setQuitLocation(new Location(world, 10.5, 64.0, -20.25, 15f, 30f));

        assertTrue(dataSource.updateOnQuit(auth));

        assertFalse(dataSource.isLogged("bobby"));
        assertFalse(dataSource.hasSession("bobby"));
        PlayerAuth saved = dataSource.getAuth("bobby");
        assertEquals("BOBBY", saved.getRealName());
        assertEquals("203.0.113.5", saved.getLastIp());
        assertEquals(Long.valueOf(1234L), saved.getLastLogin());
        assertEquals(10.5, saved.getQuitLocX());
        assertEquals(64.0, saved.getQuitLocY());
        assertEquals(-20.25, saved.getQuitLocZ());
        assertEquals("world", saved.getWorld());
        assertEquals(15f, saved.getYaw());
        assertEquals(30f, saved.getPitch());
    }

    @Test
    void shouldLeaveQuitLocationUntouchedWhenSnapshotHasNone() {
        DataSource dataSource = getDataSource("salt");
        PlayerAuth auth = PlayerAuth.builder().name("bobby").lastIp("198.51.100.7").build();
        auth.setWorld(null); // no resolved location: the stored one must survive

        assertTrue(dataSource.updateOnQuit(auth));

        assertFalse(dataSource.isLogged("bobby"));
        PlayerAuth saved = dataSource.getAuth("bobby");
        assertEquals("198.51.100.7", saved.getLastIp());
        assertEquals(1.05, saved.getQuitLocX());
        assertEquals("world", saved.getWorld());
    }
}
