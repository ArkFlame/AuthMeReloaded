package fr.xephi.authme.data.captcha;

import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.data.ConcurrentTestSupport;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import fr.xephi.authme.util.expiring.TimedCounter;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Locale;

import static fr.xephi.authme.AuthMeMatchers.stringWithLength;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Test for {@link LoginCaptchaManager}.
 */
class LoginCaptchaManagerTest {

    @Test
    void shouldAddCounts() {
        // given
        Settings settings = mockSettings(3, 4);
        LoginCaptchaManager manager = new LoginCaptchaManager(settings);
        String player = "tester";

        // when
        for (int i = 0; i < 2; ++i) {
            manager.increaseLoginFailureCount(player);
        }

        // then
        assertThat(manager.isCaptchaRequired(player), equalTo(false));
        manager.increaseLoginFailureCount(player);
        assertThat(manager.isCaptchaRequired(player.toUpperCase(Locale.ROOT)), equalTo(true));
        assertThat(manager.isCaptchaRequired("otherPlayer"), equalTo(false));
    }

    @ParameterizedTest
    @CsvSource({"4, true", "9, false"})
    void shouldCheckCode(int captchaLength, boolean useCorrectCode) {
        // given
        String name = "Miner";
        Player player = mock(Player.class);
        given(player.getName()).willReturn(name);
        LoginCaptchaManager manager = new LoginCaptchaManager(mockSettings(1, captchaLength));
        String captchaCode = manager.getCaptchaCodeOrGenerateNew(name);

        // when
        boolean result = manager.checkCode(player, useCorrectCode ? captchaCode : "wrongcode");

        // then
        assertThat(captchaCode, stringWithLength(captchaLength));
        assertThat(result, equalTo(useCorrectCode));
        if (useCorrectCode) {
            // Supplying correct code clears the entry, and a code is invalid if no entry is present
            assertThat(manager.checkCode(player, "bogus"), equalTo(false));
        } else {
            // A failed check generates a new code
            assertThat(manager.getCaptchaCodeOrGenerateNew(name), not(equalTo(captchaCode)));
        }
    }

    @Test
    void shouldAcceptCodeOnlyOnceUnderConcurrentChecks() throws Exception {
        // given
        String name = "Miner";
        Player player = mock(Player.class);
        given(player.getName()).willReturn(name);
        LoginCaptchaManager manager = new LoginCaptchaManager(mockSettings(1, 8));
        String captchaCode = manager.getCaptchaCodeOrGenerateNew(name);

        // when
        int accepted = ConcurrentTestSupport.countAccepted(8, () -> manager.checkCode(player, captchaCode));

        // then
        assertThat(accepted, equalTo(1));
    }

    @Test
    void shouldHaveSameCodeAfterGeneration() {
        // given
        String player = "Tester";
        LoginCaptchaManager manager = new LoginCaptchaManager(mockSettings(1, 5));

        // when
        String code = manager.getCaptchaCodeOrGenerateNew(player);

        // then
        assertThat(code.length(), equalTo(5));
        assertThat(manager.getCaptchaCodeOrGenerateNew(player), equalTo(code));
        assertThat(manager.getCaptchaCodeOrGenerateNew(player), equalTo(code));
    }

    @Test
    void shouldIncreaseAndResetCount() {
        // given
        String player = "plaYer";
        Settings settings = mockSettings(2, 3);
        LoginCaptchaManager manager = new LoginCaptchaManager(settings);

        // when
        manager.increaseLoginFailureCount(player);
        manager.increaseLoginFailureCount(player);

        // then
        assertThat(manager.isCaptchaRequired(player), equalTo(true));
        assertHasCount(manager, player, 2);

        // when 2
        manager.resetLoginFailureCount(player);

        // then 2
        assertThat(manager.isCaptchaRequired(player), equalTo(false));
        assertHasCount(manager, player, 0);
    }

    @Test
    void shouldClearCountWhenCaptchaWasDisabledAtLoginTime() {
        // given
        String player = "plaYer";
        Settings settings = mockSettings(2, 3);
        LoginCaptchaManager manager = new LoginCaptchaManager(settings);
        manager.increaseLoginFailureCount(player);
        manager.increaseLoginFailureCount(player);
        assertThat(manager.isCaptchaRequired(player), equalTo(true));
        given(settings.getProperty(SecuritySettings.ENABLE_LOGIN_FAILURE_CAPTCHA)).willReturn(false);
        manager.reload(settings);
        // when
        manager.resetLoginFailureCount(player);
        given(settings.getProperty(SecuritySettings.ENABLE_LOGIN_FAILURE_CAPTCHA)).willReturn(true);
        manager.reload(settings);
        // then
        assertThat(manager.isCaptchaRequired(player), equalTo(false));
        assertHasCount(manager, player, 0);
    }
    @Test
    void shouldNotIncreaseCountForDisabledCaptcha() {
        // given
        String player = "someone_";
        Settings settings = mockSettings(1, 3);
        given(settings.getProperty(SecuritySettings.ENABLE_LOGIN_FAILURE_CAPTCHA)).willReturn(false);
        LoginCaptchaManager manager = new LoginCaptchaManager(settings);

        // when
        manager.increaseLoginFailureCount(player);

        // then
        assertThat(manager.isCaptchaRequired(player), equalTo(false));
        assertHasCount(manager, player, 0);
    }

    @Test
    void shouldNotCheckCountIfCaptchaIsDisabled() {
        // given
        String player = "Robert001";
        Settings settings = mockSettings(1, 5);
        LoginCaptchaManager manager = new LoginCaptchaManager(settings);
        given(settings.getProperty(SecuritySettings.ENABLE_LOGIN_FAILURE_CAPTCHA)).willReturn(false);

        // when
        manager.increaseLoginFailureCount(player);
        // assumptions
        assertThat(manager.isCaptchaRequired(player), equalTo(true));
        assertHasCount(manager, player, 1);
        // end assumptions
        manager.reload(settings);
        boolean result = manager.isCaptchaRequired(player);

        // then
        assertThat(result, equalTo(false));
    }

    @Test
    void shouldClearAllStateForPlayer() {
        // given
        String player = "plaYer";
        LoginCaptchaManager manager = new LoginCaptchaManager(mockSettings(1, 8));
        manager.increaseLoginFailureCount(player);
        String code = manager.getCaptchaCodeOrGenerateNew(player);
        assertThat(manager.isCaptchaRequired(player), equalTo(true));

        Player bukkitPlayer = mock(Player.class);
        given(bukkitPlayer.getName()).willReturn(player);

        // when
        manager.clearCaptcha(player);

        // then: neither the failure count nor the code survives
        assertThat(manager.isCaptchaRequired(player), equalTo(false));
        assertHasCount(manager, player, 0);
        assertThat(manager.checkCode(bukkitPlayer, code), equalTo(false));
    }

    @Test
    void shouldNotValidateCodeWhileDisabled() {
        // given
        String player = "plaYer";
        Settings settings = mockSettings(1, 8);
        LoginCaptchaManager manager = new LoginCaptchaManager(settings);
        String code = manager.getCaptchaCodeOrGenerateNew(player);
        Player bukkitPlayer = mock(Player.class);
        given(bukkitPlayer.getName()).willReturn(player);
        given(settings.getProperty(SecuritySettings.ENABLE_LOGIN_FAILURE_CAPTCHA)).willReturn(false);
        manager.reload(settings);

        // when / then
        assertThat(manager.checkCode(bukkitPlayer, code), equalTo(false));
    }

    @Test
    void shouldKeepReloadedConfigVolatile() throws NoSuchFieldException {
        // reload() writes the config on the main thread; login threads read it while checking captchas
        ConcurrentTestSupport.assertFieldsAreVolatile(LoginCaptchaManager.class, "isEnabled", "threshold");
        ConcurrentTestSupport.assertFieldsAreVolatile(RegistrationCaptchaManager.class, "isEnabled");
        ConcurrentTestSupport.assertFieldsAreVolatile(CaptchaCodeStorage.class, "captchaLength");
    }

    private static Settings mockSettings(int maxTries, int captchaLength) {
        Settings settings = mock(Settings.class);
        given(settings.getProperty(SecuritySettings.ENABLE_LOGIN_FAILURE_CAPTCHA)).willReturn(true);
        given(settings.getProperty(SecuritySettings.MAX_LOGIN_TRIES_BEFORE_CAPTCHA)).willReturn(maxTries);
        given(settings.getProperty(SecuritySettings.CAPTCHA_LENGTH)).willReturn(captchaLength);
        given(settings.getProperty(SecuritySettings.CAPTCHA_COUNT_MINUTES_BEFORE_RESET)).willReturn(30);
        return settings;
    }

    private static void assertHasCount(LoginCaptchaManager manager, String player, Integer count) {
        TimedCounter<String> playerCounts = ReflectionTestUtils
            .getFieldValue(LoginCaptchaManager.class, manager, "playerCounts");
        assertThat(playerCounts.get(player.toLowerCase(Locale.ROOT)), equalTo(count));
    }
}
