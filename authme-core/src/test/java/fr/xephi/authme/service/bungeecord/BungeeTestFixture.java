package fr.xephi.authme.service.bungeecord;
import fr.xephi.authme.AuthMe;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.settings.Settings;
import org.bukkit.Server;
import org.bukkit.plugin.messaging.Messenger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockMakers;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import static org.mockito.BDDMockito.given;
/**
 * Shared mocks for BungeeCord service tests.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
abstract class BungeeTestFixture {
    @Mock(mockMaker = MockMakers.INLINE)
    protected AuthMe plugin;
    @Mock(mockMaker = MockMakers.INLINE)
    protected BukkitService bukkitService;
    @Mock(mockMaker = MockMakers.INLINE)
    protected Settings settings;
    @Mock(mockMaker = MockMakers.INLINE)
    protected Server server;
    @Mock(mockMaker = MockMakers.INLINE)
    protected Messenger messenger;
    @BeforeEach
    void setUpMessenger() {
        given(plugin.getServer()).willReturn(server);
        given(server.getMessenger()).willReturn(messenger);
    }
}
