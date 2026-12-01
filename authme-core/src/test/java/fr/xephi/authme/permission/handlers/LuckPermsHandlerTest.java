package fr.xephi.authme.permission.handlers;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.limbo.UserGroup;
import fr.xephi.authme.permission.DefaultPermission;
import fr.xephi.authme.permission.PermissionNode;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedDataManager;
import net.luckperms.api.cacheddata.CachedPermissionData;
import net.luckperms.api.model.user.User;
import net.luckperms.api.model.user.UserManager;
import net.luckperms.api.query.QueryOptions;
import net.luckperms.api.util.Tristate;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Test for the primary-group lookup of {@link LuckPermsHandler}.
 */
class LuckPermsHandlerTest {

    private final LuckPerms luckPerms = mock(LuckPerms.class);
    private final UserManager userManager = mock(UserManager.class);
    private final OfflinePlayer player = mock(OfflinePlayer.class);

    private LuckPermsHandler handler;

    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void init() throws PermissionHandlerException {
        ReflectionTestUtils.setField(LuckPermsProvider.class, null, "instance", luckPerms);
        given(luckPerms.getUserManager()).willReturn(userManager);
        given(player.getName()).willReturn("Player");
        handler = new LuckPermsHandler();
    }

    @AfterEach
    void clearApi() {
        ReflectionTestUtils.setField(LuckPermsProvider.class, null, "instance", null);
    }

    @Test
    void shouldResolvePrimaryGroupWithOneUserLookup() {
        User user = mock(User.class);
        given(userManager.getUser("Player")).willReturn(user);
        given(user.getPrimaryGroup()).willReturn("admin");

        assertThat(handler.getPrimaryGroup(player), equalTo(new UserGroup("admin")));

        verify(userManager, times(1)).getUser("Player");
        verify(user, times(1)).getPrimaryGroup();
        verify(luckPerms, never()).getGroupManager();
    }

    @Test
    void shouldReturnNullForBlankPrimaryGroup() {
        User user = mock(User.class);
        given(userManager.getUser("Player")).willReturn(user);
        given(user.getPrimaryGroup()).willReturn("  ");

        assertThat(handler.getPrimaryGroup(player), nullValue());

        verify(user, times(1)).getPrimaryGroup();
        verify(luckPerms, never()).getGroupManager();
    }

    @Test
    void shouldReturnNullForUnloadedUser() {
        given(userManager.getUser("Player")).willReturn(null);

        assertThat(handler.getPrimaryGroup(player), nullValue());

        verify(luckPerms, never()).getGroupManager();
    }

    @Test
    void shouldFallBackToNodeDefaultWhenUserIsNotLoaded() {
        given(userManager.getUser("Player")).willReturn(null);
        PermissionNode node = mock(PermissionNode.class);
        given(node.getDefaultPermission()).willReturn(DefaultPermission.ALLOWED);

        assertThat(handler.hasPermissionOffline("Player", node), equalTo(true));
    }

    @Test
    void shouldEvaluatePermissionWithResolvedQueryOptions() {
        User user = mock(User.class);
        QueryOptions queryOptions = mock(QueryOptions.class);
        CachedDataManager cachedData = mock(CachedDataManager.class);
        CachedPermissionData permissionData = mock(CachedPermissionData.class);
        PermissionNode node = mock(PermissionNode.class);
        given(userManager.getUser("Player")).willReturn(user);
        given(user.getQueryOptions()).willReturn(queryOptions);
        given(user.getCachedData()).willReturn(cachedData);
        given(cachedData.getPermissionData(queryOptions)).willReturn(permissionData);
        given(node.getNode()).willReturn("authme.test");
        given(permissionData.checkPermission("authme.test")).willReturn(Tristate.TRUE);

        assertThat(handler.hasPermissionOffline("Player", node), equalTo(true));

        verify(cachedData).getPermissionData(queryOptions);
    }
}
