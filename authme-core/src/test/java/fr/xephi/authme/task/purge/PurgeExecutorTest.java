package fr.xephi.authme.task.purge;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.initialization.StartupTestExtension;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.permission.PermissionsManager;
import fr.xephi.authme.service.PluginHookService;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.PurgeSettings;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Logger;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Test for the file and permission purges of {@link PurgeExecutor}.
 */
@ExtendWith({MockitoExtension.class, StartupTestExtension.class})
class PurgeExecutorTest {

    @InjectMocks
    private PurgeExecutor executor;

    @Mock
    private Settings settings;
    @Mock
    private PermissionsManager permissionsManager;
    @Mock
    private PluginHookService pluginHookService;
    @Mock
    private DataSource dataSource;
    @Mock
    private Server server;

    @TempDir
    File tempDir;

    private static OfflinePlayer playerWithId(UUID id) {
        OfflinePlayer player = mock(OfflinePlayer.class);
        given(player.getUniqueId()).willReturn(id);
        return player;
    }

    private static File touch(File folder, String name) throws IOException {
        File file = new File(folder, name);
        file.getParentFile().mkdirs();
        assertThat(file.createNewFile(), equalTo(true));
        return file;
    }

    @ParameterizedTest
    @CsvSource({"false, world/players/, .dat", "true, userdata/, .yml"})
    void shouldDeleteOnlyFilesOfPurgedPlayers(boolean essentials, String folder, String extension)
            throws IOException {
        UUID purged = UUID.randomUUID();
        UUID kept = UUID.randomUUID();
        if (essentials) {
            given(settings.getProperty(PurgeSettings.REMOVE_ESSENTIALS_FILES)).willReturn(true);
            given(pluginHookService.getEssentialsDataFolder()).willReturn(tempDir);
        } else {
            given(settings.getProperty(PurgeSettings.REMOVE_PLAYER_DAT)).willReturn(true);
            given(settings.getProperty(PurgeSettings.DEFAULT_WORLD)).willReturn("world");
            given(server.getWorldContainer()).willReturn(tempDir);
        }
        File purgedFile = touch(tempDir, folder + purged + extension);
        File keptFile = touch(tempDir, folder + kept + extension);
        OfflinePlayer player = playerWithId(purged);
        if (essentials) {
            executor.purgeEssentials(Collections.singletonList(player));
        } else {
            executor.purgeDat(Collections.singletonList(player));
        }
        assertThat(purgedFile.exists(), equalTo(false));
        assertThat(keptFile.exists(), equalTo(true));
    }

    @Test
    void shouldLeaveDatFilesAloneWhenThePurgeIsDisabled() throws IOException {
        UUID id = UUID.randomUUID();
        given(settings.getProperty(PurgeSettings.REMOVE_PLAYER_DAT)).willReturn(false);
        File file = touch(tempDir, "world/players/" + id + ".dat");

        executor.purgeDat(Collections.singletonList(mock(OfflinePlayer.class)));

        assertThat(file.exists(), equalTo(true));
    }

    @Test
    void shouldSkipEssentialsWhenThePluginIsNotLoaded() {
        given(settings.getProperty(PurgeSettings.REMOVE_ESSENTIALS_FILES)).willReturn(true);
        given(pluginHookService.getEssentialsDataFolder()).willReturn(null);

        executor.purgeEssentials(Collections.singletonList(mock(OfflinePlayer.class)));

        verify(pluginHookService).getEssentialsDataFolder();
    }

    @Test
    void shouldOnlyRemoveGroupsOfPlayersWhoseDataCouldBeLoaded() {
        OfflinePlayer loaded = mock(OfflinePlayer.class);
        OfflinePlayer failed = mock(OfflinePlayer.class);
        given(settings.getProperty(PurgeSettings.REMOVE_PERMISSIONS)).willReturn(true);
        given(permissionsManager.loadUserData(loaded)).willReturn(true);
        given(permissionsManager.loadUserData(failed)).willReturn(false);

        executor.purgePermissions(Arrays.asList(loaded, failed));

        verify(permissionsManager).removeAllGroups(loaded);
        verify(permissionsManager, never()).removeAllGroups(failed);
    }

    @Test
    void shouldMatchNameKeyedFilesCaseInsensitively() throws IOException {
        File matching = touch(tempDir, "Alpha");
        File other = touch(tempDir, "bravo");

        int deleted = executor.deleteFilesMatching(tempDir, Collections.singletonList("ALPHA"),
            Function.identity());

        assertThat(deleted, equalTo(1));
        assertThat(matching.exists(), equalTo(false));
        assertThat(other.exists(), equalTo(true));
    }

    @Test
    void shouldExtractOwnerFromInventoryFileName() throws IOException {
        File matching = touch(tempDir, "alpha_creative.yml");
        File other = touch(tempDir, "bravo.yml");

        int deleted = executor.deleteFilesMatching(tempDir, Collections.singletonList("Alpha"),
            PurgeExecutor::inventoryOwner);

        assertThat(deleted, equalTo(1));
        assertThat(matching.exists(), equalTo(false));
        assertThat(other.exists(), equalTo(true));
    }

    @Test
    void shouldNotDeleteDirectoriesDuringNameKeyedPurge() throws IOException {
        File matchingDirectory = new File(tempDir, "alpha");
        assertThat(matchingDirectory.mkdirs(), equalTo(true));
        File inside = touch(matchingDirectory, "keep.txt");

        int deleted = executor.deleteFilesMatching(tempDir, Collections.singletonList("alpha"),
            Function.identity());

        assertThat(deleted, equalTo(0));
        assertThat(inside.exists(), equalTo(true));
    }

    @Test
    void shouldContinueWithOtherTargetsWhenAccountPurgeFails() {
        OfflinePlayer player = mock(OfflinePlayer.class);
        given(settings.getProperty(PurgeSettings.REMOVE_PERMISSIONS)).willReturn(true);
        given(permissionsManager.loadUserData(player)).willReturn(true);
        doThrow(new IllegalStateException("database unavailable"))
            .when(dataSource).purgeRecords(anyCollection());

        executor.executePurge(Collections.singletonList(player), Collections.singletonList("alpha"));

        verify(permissionsManager).removeAllGroups(player);
    }

    @Test
    void shouldLogRequestedAndSkippedAccountsInsteadOfDeletedCount() {
        Logger logger = TestHelper.setupLogger();
        given(dataSource.isAuthAvailable("alpha")).willReturn(true);
        given(dataSource.isAuthAvailable("missing")).willReturn(false);

        executor.purgeFromAuthMe(Arrays.asList("alpha", "missing"));

        verify(dataSource).purgeRecords(Arrays.asList("alpha", "missing"));
        ArgumentCaptor<String> infos = ArgumentCaptor.forClass(String.class);
        verify(logger, atLeastOnce()).info(infos.capture());
        String messages = String.join(" | ", infos.getAllValues());
        assertThat(messages, containsString("Requested purge of 2 user account(s)"));
        assertThat(messages, containsString("1 had an account and were submitted for deletion"));
        assertThat(messages, containsString("1 skipped (no account found)"));
        assertThat(messages, not(containsString("Deleted 2 user accounts")));
    }

    @Test
    void shouldReportFailedAccountsWhenDeletionThrows() {
        Logger logger = TestHelper.setupLogger();
        given(dataSource.isAuthAvailable("alpha")).willReturn(true);
        doThrow(new IllegalStateException("database unavailable"))
            .when(dataSource).purgeRecords(anyCollection());

        assertThrows(IllegalStateException.class,
            () -> executor.purgeFromAuthMe(Collections.singletonList("alpha")));

        ArgumentCaptor<String> warnings = ArgumentCaptor.forClass(String.class);
        verify(logger).warning(warnings.capture());
        assertThat(warnings.getValue(), containsString("Requested purge of 1 user account(s)"));
        assertThat(warnings.getValue(), containsString("deletion failed"));
    }
}
