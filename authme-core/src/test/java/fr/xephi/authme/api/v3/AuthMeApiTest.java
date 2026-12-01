package fr.xephi.authme.api.v3;

import fr.xephi.authme.AuthMe;
import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.process.Management;
import fr.xephi.authme.process.register.executors.ApiPasswordRegisterParams;
import fr.xephi.authme.process.register.executors.RegistrationMethod;
import fr.xephi.authme.security.PasswordSecurity;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.service.GeoIpService;
import fr.xephi.authme.service.ValidationService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static fr.xephi.authme.IsEqualByReflectionMatcher.hasEqualValuesOnAllFields;
import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.hamcrest.MockitoHamcrest.argThat;

/**
 * Test for {@link AuthMeApi}.
 */
@ExtendWith(MockitoExtension.class)
class AuthMeApiTest {

    @InjectMocks
    private AuthMeApi api;

    @Mock
    private ValidationService validationService;
    @Mock
    private DataSource dataSource;
    @Mock
    private Management management;
    @Mock
    private PasswordSecurity passwordSecurity;
    @Mock
    private PlayerCache playerCache;
    @Mock
    private AuthMe authMe;
    @Mock
    private GeoIpService geoIpService;

    private static Object previousServer;
    private static AuthMeApi previousSingleton;

    // Snapshot before MockitoExtension constructs the @InjectMocks instance, which itself overwrites the singleton.
    @BeforeAll
    static void snapshotStatics() {
        previousServer = ReflectionTestUtils.getFieldValue(Bukkit.class, null, "server");
        previousSingleton = AuthMeApi.getInstance();
    }

    @AfterEach
    void restoreStatics() {
        ReflectionTestUtils.setField(Bukkit.class, null, "server", previousServer);
        ReflectionTestUtils.setField(AuthMeApi.class, null, "singleton", previousSingleton);
    }

    @Test
    void shouldReturnInstanceOrNull() {
        AuthMeApi result = AuthMeApi.getInstance();
        assertThat(result, sameInstance(api));

        ReflectionTestUtils.setField(AuthMeApi.class, null, "singleton", null);
        assertThat(AuthMeApi.getInstance(), nullValue());
    }

    @Test
    void shouldReportApiAvailability() {
        ReflectionTestUtils.setField(AuthMeApi.class, null, "singleton", api);
        assertThat(AuthMeApi.isAvailable(), equalTo(true));

        ReflectionTestUtils.setField(AuthMeApi.class, null, "singleton", null);
        assertThat(AuthMeApi.isAvailable(), equalTo(false));
    }

    @Test
    void shouldClearOnlyTheSingletonOfTheDisabledPlugin() {
        // given
        AuthMe otherPlugin = mock(AuthMe.class);
        AuthMeApi otherApi = mock(AuthMeApi.class);
        ReflectionTestUtils.setField(AuthMeApi.class, otherApi, "plugin", otherPlugin);
        ReflectionTestUtils.setField(AuthMeApi.class, null, "singleton", otherApi);

        // when - a shutdown of a different plugin instance must not clear the active API
        AuthMeApi.clearInstance(authMe);

        // then
        assertThat(AuthMeApi.getInstance(), sameInstance(otherApi));
        AuthMeApi.clearInstance(otherPlugin);
        assertThat(AuthMeApi.getInstance(), nullValue());
    }

    @Test
    void shouldReturnIfPlayerIsAuthenticated() {
        // given
        String name = "Bobby";
        Player player = mockPlayerWithName(name);
        given(playerCache.isAuthenticated(name)).willReturn(true);

        // when
        boolean result = api.isAuthenticated(player);

        // then
        verify(playerCache).isAuthenticated(name);
        assertThat(result, equalTo(true));
    }

    @Test
    void shouldReturnIfPlayerIsNpc() {
        // given
        Player player = mock(Player.class);
        given(player.hasMetadata("NPC")).willReturn(true);

        // when
        boolean result = api.isNpc(player);

        // then
        assertThat(result, equalTo(true));
        verify(player).hasMetadata("NPC");
    }

    @Test
    void shouldReturnIfPlayerIsUnrestricted() {
        // given
        String name = "Tester";
        Player player = mockPlayerWithName(name);
        given(validationService.isUnrestricted(name)).willReturn(true);

        // when
        boolean result = api.isUnrestricted(player);

        // then
        verify(validationService).isUnrestricted(name);
        assertThat(result, equalTo(true));
    }

    @Test
    void shouldGetLastLocation() {
        // given
        String name = "Gary";
        Player player = mockPlayerWithName(name);
        PlayerAuth auth = PlayerAuth.builder().name(name)
            .locWorld("world")
            .locX(12.4)
            .locY(24.6)
            .locZ(-438.2)
            .locYaw(3.41f)
            .locPitch(0.29f)
            .build();
        given(playerCache.getAuth(name)).willReturn(auth);
        Server server = mock(Server.class);
        ReflectionTestUtils.setField(Bukkit.class, null, "server", server);
        World world = mock(World.class);
        given(server.getWorld(auth.getWorld())).willReturn(world);

        // when
        Location result = api.getLastLocation(player);

        // then
        assertThat(result.getX(), equalTo(auth.getQuitLocX()));
        assertThat(result.getY(), equalTo(auth.getQuitLocY()));
        assertThat(result.getZ(), equalTo(auth.getQuitLocZ()));
        assertThat(result.getWorld(), equalTo(world));
        assertThat(result.getYaw(), equalTo(auth.getYaw()));
        assertThat(result.getPitch(), equalTo(auth.getPitch()));
    }

    @Test
    void shouldGetLastIp() {
        // given
        String name = "Gabriel";
        PlayerAuth auth = PlayerAuth.builder().name(name)
            .lastIp("93.23.44.55")
            .build();
        given(playerCache.getAuth(name)).willReturn(auth);

        // when
        String result = api.getLastIp(name);

        // then
        assertThat(result, equalTo("93.23.44.55"));
    }

    @Test
    void shouldReturnNullAsLastIpForUnknownUser() {
        // given
        String name = "Harrison";
        given(playerCache.getAuth(name)).willReturn(null);
        given(dataSource.getAuth(name)).willReturn(null);

        // when
        String result = api.getLastIp(name);

        // then
        assertThat(result, nullValue());
        verify(playerCache).getAuth(name);
        verify(dataSource).getAuth(name);
    }

    @Test
    void shouldGetLastLogin() {
        // given
        String name = "David";
        PlayerAuth auth = PlayerAuth.builder().name(name)
            .lastLogin(1501597979L)
            .build();
        given(playerCache.getAuth(name)).willReturn(auth);

        // when
        Date dateResult = api.getLastLogin(name);
        Instant instantResult = api.getLastLoginTime(name);

        // then
        assertThat(dateResult, equalTo(new Date(1501597979L)));
        assertThat(instantResult, equalTo(Instant.ofEpochMilli(1501597979L)));
    }

    @Test
    void shouldHandleNullLastLogin() {
        // given
        String name = "John";
        PlayerAuth auth = PlayerAuth.builder().name(name)
            .lastLogin(null)
            .build();
        given(dataSource.getAuth(name)).willReturn(auth);

        // when
        Date dateResult = api.getLastLogin(name);
        Instant instantResult = api.getLastLoginTime(name);

        // then
        assertThat(dateResult, nullValue());
        assertThat(instantResult, nullValue());
        verify(dataSource, times(2)).getAuth(name);
    }

    @Test
    void shouldReturnNullLastLoginForUnknownPlayer() {
        // given / when
        Instant result = api.getLastLoginTime("notAPlayer");

        // then
        assertThat(result, nullValue());
    }

    @Test
    void shouldReturnNullForUnavailablePlayer() {
        // given
        String name = "Numan";
        Player player = mockPlayerWithName(name);
        given(playerCache.getAuth(name)).willReturn(null);

        // when
        Location result = api.getLastLocation(player);

        // then
        assertThat(result, nullValue());
    }

    @Test
    void shouldReturnNullForUnloadedWorld() {
        // given
        String name = "Walter";
        Player player = mockPlayerWithName(name);
        PlayerAuth auth = PlayerAuth.builder().name(name)
            .locWorld("deleted_world")
            .locX(1.0)
            .locY(2.0)
            .locZ(3.0)
            .build();
        given(playerCache.getAuth(name)).willReturn(auth);
        Server server = mock(Server.class);
        ReflectionTestUtils.setField(Bukkit.class, null, "server", server);
        given(server.getWorld(auth.getWorld())).willReturn(null);

        // when
        Location result = api.getLastLocation(player);

        // then
        assertThat(result, nullValue());
    }

    @Test
    void shouldCheckForRegisteredName() {
        // given
        String name = "toaster";
        given(dataSource.isAuthAvailable(name)).willReturn(true);

        // when
        boolean result = api.isRegistered(name);

        // then
        assertThat(result, equalTo(true));
    }

    @Test
    void shouldCheckPassword() {
        // given
        String playerName = "Robert";
        String password = "someSecretPhrase2983";
        given(passwordSecurity.comparePassword(password, playerName)).willReturn(true);

        // when
        boolean result = api.checkPassword(playerName, password);

        // then
        verify(passwordSecurity).comparePassword(password, playerName);
        assertThat(result, equalTo(true));
    }

    @ParameterizedTest
    @MethodSource("registeredNameCases")
    void shouldReturnRegisteredNames(String[] names, boolean realNames) {
        // given
        List<PlayerAuth> auths = Arrays.stream(names)
            .map(name -> realNames
                ? PlayerAuth.builder().name(name).realName(name).build()
                : PlayerAuth.builder().name(name).build())
            .collect(Collectors.toList());
        given(dataSource.getAllAuths()).willReturn(auths);

        // when
        List<String> result = realNames ? api.getRegisteredRealNames() : api.getRegisteredNames();

        // then
        assertThat(result, contains(names));
    }

    private static Stream<Arguments> registeredNameCases() {
        return Stream.of(
            Arguments.of(new String[]{"bobby", "peter", "elisabeth", "craig"}, false),
            Arguments.of(new String[]{"Bobby", "peter", "Elisabeth", "CRAIG"}, true));
    }

    @Test
    void shouldUnregisterPlayer() {
        // given
        String name = "Donald";
        Player player = mockPlayerWithName(name);

        // when
        api.forceUnregister(player);

        // then
        verify(management).performUnregisterByAdmin(null, name, player);
    }

    @Test
    void shouldUnregisterPlayerByName() {
        // given
        Server server = mock(Server.class);
        ReflectionTestUtils.setField(Bukkit.class, null, "server", server);
        String name = "tristan";
        Player player = mock(Player.class);
        given(server.getPlayerExact(name)).willReturn(player);

        // when
        api.forceUnregister(name);

        // then
        verify(management).performUnregisterByAdmin(null, name, player);
    }

    @Test
    void shouldChangePassword() {
        // given
        String name = "Bobby12";
        String password = "resetPw!";

        // when
        api.changePassword(name, password);

        // then
        verify(management).performPasswordChangeAsAdmin(null, name, password);
    }

    @Test
    void shouldReturnAuthMeInstance() {
        // given / when
        AuthMe result = api.getPlugin();

        // then
        assertThat(result, equalTo(authMe));
    }

    @Test
    void shouldReturnVersion() {
        // given / when
        String result = api.getPluginVersion();

        // then
        assertThat(result, equalTo(AuthMe.getPluginVersion()));
    }

    @Test
    void shouldForceLogin() {
        // given
        Player player = mock(Player.class);

        // when
        api.forceLogin(player);

        // then
        verify(management).forceLogin(player);
    }

    @Test
    void shouldForceLoginFromProxyByName() {
        // given
        String playerName = "Connor";

        // when
        api.forceLoginFromProxy(playerName);

        // then
        verify(management).forceLoginFromProxy(playerName);
    }

    @Test
    void shouldRejectNullNameForProxyForceLogin() {
        assertThrows(IllegalArgumentException.class, () -> api.forceLoginFromProxy(null));
        verifyNoInteractions(management);
    }

    @Test
    void shouldForceLogout() {
        // given
        Player player = mock(Player.class);

        // when
        api.forceLogout(player);

        // then
        verify(management).performLogout(player);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldForceRegister(boolean autoLogin) {
        // given
        Player player = mock(Player.class);
        String pass = "test235";

        // when
        if (autoLogin) {
            api.forceRegister(player, pass);
        } else {
            api.forceRegister(player, pass, autoLogin);
        }

        // then - build the expected value before recording matchers: its constructor calls a mock
        ApiPasswordRegisterParams expected = ApiPasswordRegisterParams.of(player, pass, autoLogin);
        verify(management).performRegister(eq(RegistrationMethod.API_REGISTRATION),
            argThat(hasEqualValuesOnAllFields(expected)));
    }

    @Test
    void shouldRegisterPlayer() {
        // given
        String name = "Marco";
        String password = "myP4ss";
        HashedPassword hashedPassword = new HashedPassword("0395872SLKDFJOWEIUTEJSD");
        given(passwordSecurity.computeHash(password, name.toLowerCase(Locale.ROOT))).willReturn(hashedPassword);
        given(dataSource.saveAuth(any(PlayerAuth.class))).willReturn(true);

        // when
        boolean result = api.registerPlayer(name, password);

        // then
        assertThat(result, equalTo(true));
        verify(passwordSecurity).computeHash(password, name.toLowerCase(Locale.ROOT));
        ArgumentCaptor<PlayerAuth> authCaptor = ArgumentCaptor.forClass(PlayerAuth.class);
        verify(dataSource).saveAuth(authCaptor.capture());
        assertThat(authCaptor.getValue().getNickname(), equalTo(name.toLowerCase(Locale.ROOT)));
        assertThat(authCaptor.getValue().getRealName(), equalTo(name));
        assertThat(authCaptor.getValue().getPassword(), equalTo(hashedPassword));
    }

    @Test
    void shouldNotRegisterAlreadyRegisteredPlayer() {
        // given
        String name = "jonah";
        given(dataSource.isAuthAvailable(name)).willReturn(true);

        // when
        boolean result = api.registerPlayer(name, "pass");

        // then
        assertThat(result, equalTo(false));
        verify(dataSource, only()).isAuthAvailable(name);
        verifyNoInteractions(management, passwordSecurity);
    }

    @Test
    void shouldGetNamesByIp() {
        // given
        String ip = "123.123.123.123";
        List<String> names = Arrays.asList("Morgan", "Batista", "QUINN");
        given(dataSource.getAllAuthsByIp(ip)).willReturn(names);

        // when
        List<String> result = api.getNamesByIp(ip);

        // then
        assertThat(result, equalTo(names));
        assertThat(result, not(sameInstance(names)));
        verify(dataSource).getAllAuthsByIp(ip);
    }

    @Test
    void shouldReturnGeoIpInfo() {
        // given
        String ip = "127.127.12.1";
        given(geoIpService.getCountryCode(ip)).willReturn("XA");
        given(geoIpService.getCountryName(ip)).willReturn("Syldavia");

        // when
        String countryCode = api.getCountryCode(ip);
        String countryName = api.getCountryName(ip);

        // then
        assertThat(countryCode, equalTo("XA"));
        assertThat(countryName, equalTo("Syldavia"));
    }

    @Test
    void shouldReturnAuthMePlayerInfo() {
        // given
        PlayerAuth auth = PlayerAuth.builder()
            .name("bobb")
            .realName("Bobb")
            .registrationDate(1433166082000L)
            .build();
        given(dataSource.getAuth("bobb")).willReturn(auth);

        // when
        Optional<AuthMePlayer> result = api.getPlayerInfo("bobb");

        // then
        AuthMePlayer playerInfo = result.get();
        assertThat(playerInfo.getName(), equalTo("Bobb"));
        assertThat(playerInfo.getRegistrationDate(), equalTo(Instant.ofEpochMilli(1433166082000L)));
    }

    @Test
    void shouldReturnNullForNonExistentAuth() {
        // given / when
        Optional<AuthMePlayer> result = api.getPlayerInfo("doesNotExist");

        // then
        assertThat(result.isPresent(), equalTo(false));
        verify(playerCache).getAuth("doesNotExist");
        verify(dataSource).getAuth("doesNotExist");
    }

}
