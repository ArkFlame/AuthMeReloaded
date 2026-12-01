package fr.xephi.authme.listener;

import fr.xephi.authme.data.QuickCommandsProtectionManager;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.data.limbo.LimboService;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.Messages;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.platform.ChatAdapter;
import fr.xephi.authme.platform.TeleportAdapter;
import fr.xephi.authme.process.Management;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.JoinMessageService;
import fr.xephi.authme.service.TeleportationService;
import fr.xephi.authme.service.ValidationService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.SpawnLoader;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockMakers;

/**
 * Shared mock fixture for the {@link PlayerListener} tests. All collaborator mocks use the inline
 * mock maker because several of the collaborator types and methods are final.
 */
abstract class PlayerListenerMocks {

    @InjectMocks
    PlayerListener listener;

    @Mock(mockMaker = MockMakers.INLINE)
    Settings settings;
    @Mock(mockMaker = MockMakers.INLINE)
    Messages messages;
    @Mock(mockMaker = MockMakers.INLINE)
    DataSource dataSource;
    @Mock(mockMaker = MockMakers.INLINE)
    Management management;
    @Mock(mockMaker = MockMakers.INLINE)
    BukkitService bukkitService;
    @Mock(mockMaker = MockMakers.INLINE)
    SpawnLoader spawnLoader;
    @Mock(mockMaker = MockMakers.INLINE)
    OnJoinVerifier onJoinVerifier;
    @Mock(mockMaker = MockMakers.INLINE)
    ListenerService listenerService;
    @Mock(mockMaker = MockMakers.INLINE)
    TeleportationService teleportationService;
    @Mock(mockMaker = MockMakers.INLINE)
    ValidationService validationService;
    @Mock(mockMaker = MockMakers.INLINE)
    JoinMessageService joinMessageService;
    @Mock(mockMaker = MockMakers.INLINE)
    QuickCommandsProtectionManager quickCommandsProtectionManager;
    @Mock(mockMaker = MockMakers.INLINE)
    PermissionsManager permissionsManager;
    @Mock(mockMaker = MockMakers.INLINE)
    LimboService limboService;
    @Mock(mockMaker = MockMakers.INLINE)
    ChatAdapter chatAdapter;
    @Mock(mockMaker = MockMakers.INLINE)
    TeleportAdapter teleportAdapter;
    @Mock(mockMaker = MockMakers.INLINE)
    PlayerCache playerCache;
}
