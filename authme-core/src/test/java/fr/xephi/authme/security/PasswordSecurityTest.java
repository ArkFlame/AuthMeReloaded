package fr.xephi.authme.security;

import ch.jalu.injector.Injector;
import ch.jalu.injector.InjectorBuilder;
import ch.jalu.injector.factory.Factory;
import fr.xephi.authme.ReflectionTestUtils;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.events.PasswordEncryptionEvent;
import fr.xephi.authme.security.crypts.EncryptionMethod;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.security.crypts.Joomla;
import fr.xephi.authme.security.crypts.Md5;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;
import fr.xephi.authme.settings.properties.SecuritySettings;
import org.bukkit.event.Event;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;

import static com.google.common.collect.Sets.newHashSet;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.equalToIgnoringCase;
import static org.hamcrest.Matchers.instanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.hamcrest.MockitoHamcrest.argThat;

/**
 * Test for {@link PasswordSecurity}.
 */
@ExtendWith(MockitoExtension.class)
class PasswordSecurityTest {

    @InjectMocks
    private PasswordSecurity passwordSecurity;

    @Mock
    private Settings settings;

    @Mock
    private PluginManager pluginManager;

    @Mock
    private DataSource dataSource;

    @Mock
    private Factory<EncryptionMethod> encryptionMethodFactory;

    @Mock
    private EncryptionMethod method;

    private Class<?> caughtClassInEvent;

    @BeforeAll
    static void setUpTest() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void setUpMocks() {
        caughtClassInEvent = null;

        // When the password encryption event is emitted, replace the encryption method with our mock.
        doAnswer(invocation -> {
            Object[] arguments = invocation.getArguments();
            if (arguments[0] instanceof PasswordEncryptionEvent) {
                PasswordEncryptionEvent event = (PasswordEncryptionEvent) arguments[0];
                caughtClassInEvent = event.getMethod() == null ? null : event.getMethod().getClass();
                event.setMethod(method);
            }
            return null;
        }).when(pluginManager).callEvent(any(Event.class));

        given(settings.getProperty(SecuritySettings.PASSWORD_HASH)).willReturn(HashAlgorithm.BCRYPT);
        given(settings.getProperty(SecuritySettings.LEGACY_HASHES)).willReturn(Collections.emptySet());
        given(settings.getProperty(HooksSettings.BCRYPT_LOG2_ROUND)).willReturn(8);

        Injector injector = new InjectorBuilder()
            .addDefaultHandlers("fr.xephi.authme.security.crypts")
            .create();
        injector.register(Settings.class, settings);

        given(encryptionMethodFactory.newInstance(any(Class.class))).willAnswer(invocation -> {
            Object o = injector.createIfHasDependencies(invocation.getArgument(0));
            if (o == null) {
                throw new IllegalArgumentException("Cannot create object of class '" + invocation.getArgument(0)
                    + "': missing class that needs to be provided?");
            }
            return o;
        });

        ReflectionTestUtils.invokePostConstructMethods(passwordSecurity);
    }

    @ParameterizedTest
    @CsvSource({"Tester, myPassTest, true", "My_PLayer, passw0Rd1, false"})
    void shouldReturnPasswordMatch(String playerName, String clearTextPass, boolean expectedMatch) {
        HashedPassword password = new HashedPassword("$TEST$10$SOME_HASH", null);
        // Calls to EncryptionMethod are always with the lower-case version of the name
        String playerLowerCase = playerName.toLowerCase(Locale.ROOT);

        given(dataSource.getPassword(playerName)).willReturn(password);
        given(method.comparePassword(clearTextPass, password, playerLowerCase)).willReturn(expectedMatch);

        boolean result = passwordSecurity.comparePassword(clearTextPass, playerName);

        assertThat(result, equalTo(expectedMatch));
        verify(dataSource).getPassword(playerName);
        verify(pluginManager).callEvent(any(PasswordEncryptionEvent.class));
        verify(method).comparePassword(clearTextPass, password, playerLowerCase);
    }

    @Test
    void shouldReturnFalseIfPlayerDoesNotExist() {
        String playerName = "bobby";
        String clearTextPass = "tables";
        given(dataSource.getPassword(playerName)).willReturn(null);

        boolean result = passwordSecurity.comparePassword(clearTextPass, playerName);

        assertThat(result, equalTo(false));
        verify(dataSource).getPassword(playerName);
        verify(method, never()).comparePassword(anyString(), any(HashedPassword.class), anyString());
    }

    @Test
    void shouldRejectNullPasswordInputs() {
        HashedPassword password = new HashedPassword("$TEST$10$SOME_HASH");
        assertThat(passwordSecurity.comparePassword(null, password, "bobby"), equalTo(false));
        assertThat(passwordSecurity.comparePassword("secret", null, "bobby"), equalTo(false));
        assertThat(passwordSecurity.comparePassword("secret", password, null), equalTo(false));
        verify(method, never()).comparePassword(anyString(), any(HashedPassword.class), anyString());
    }

    @Test
    void shouldRejectBlankPasswordBeforeComparison() {
        given(dataSource.getPassword("bobby")).willReturn(new HashedPassword("hash"));

        assertThat(passwordSecurity.comparePassword("", "bobby"), equalTo(false));
        assertThat(passwordSecurity.comparePassword("  ", "bobby"), equalTo(false));

        verify(method, never()).comparePassword(anyString(), any(HashedPassword.class), anyString());
    }

    @Test
    void shouldRejectBlankPlayerNameWithoutLookup() {
        assertThat(passwordSecurity.comparePassword("secret", ""), equalTo(false));
        assertThat(passwordSecurity.comparePassword("secret", null), equalTo(false));
        assertThat(passwordSecurity.comparePassword("secret", new HashedPassword("hash"), "  "), equalTo(false));

        verify(dataSource, never()).getPassword(any());
        verify(method, never()).comparePassword(anyString(), any(HashedPassword.class), anyString());
    }

    @Test
    void shouldSkipBlankStoredHashAndSalt() {
        assertThat(passwordSecurity.comparePassword("secret", new HashedPassword(""), "bobby"), equalTo(false));
        given(method.hasSeparateSalt()).willReturn(true);

        assertThat(passwordSecurity.comparePassword("secret", new HashedPassword("hash", "  "), "bobby"),
            equalTo(false));

        verify(method, never()).comparePassword(anyString(), any(HashedPassword.class), anyString());
    }

    @Test
    void shouldHandleBlankPlayerNameInComputeHash() {
        HashedPassword hashedPassword = new HashedPassword("$T$est#Hash");
        given(method.computeHash("secret", "")).willReturn(hashedPassword);

        assertThat(passwordSecurity.computeHash("secret", null), equalTo(hashedPassword));
        assertThat(passwordSecurity.computeHash("secret", "  "), equalTo(hashedPassword));
    }

    private void withAlgorithms(HashAlgorithm algorithm, HashAlgorithm... legacy) {
        given(settings.getProperty(SecuritySettings.PASSWORD_HASH)).willReturn(algorithm);
        given(settings.getProperty(SecuritySettings.LEGACY_HASHES)).willReturn(newHashSet(legacy));
    }

    @ParameterizedTest
    @CsvSource({
        "MD5, $2y$10$2e6d2193f43501c926e25elvWlPmWczmrfrnbZV0dUZGITjYjnkkW, BCRYPT, true",
        "CUSTOM, 0cbc6611f5540bd0809a388dc95a615b, MD5, false"})
    void shouldAuthenticateWithLegacyHash(HashAlgorithm current, String storedHash, HashAlgorithm legacy,
                                          boolean rehash) {
        String playerName = "somePlayer";
        String playerLowerCase = playerName.toLowerCase(Locale.ROOT);
        String clearTextPass = "Test";
        HashedPassword password = new HashedPassword(storedHash);
        HashedPassword newPassword = new HashedPassword("0cbc6611f5540bd0809a388dc95a615b"); // MD5 hash for "Test"
        given(dataSource.getPassword(argThat(equalToIgnoringCase(playerName)))).willReturn(password);
        if (rehash) { // BCRYPT hash stored: current method rejects it, legacy BCRYPT matches and re-hashes
            given(method.comparePassword(clearTextPass, password, playerLowerCase)).willReturn(false);
            given(method.computeHash(clearTextPass, playerLowerCase)).willReturn(newPassword);
        } else {
            reset(pluginManager); // leave the null method from CUSTOM untouched by the encryption event
        }
        withAlgorithms(current, legacy);
        passwordSecurity.reload();

        boolean result = passwordSecurity.comparePassword(clearTextPass, playerName);

        assertThat(result, equalTo(true));
        // Data source is case-insensitive, so the player name may be queried with any case.
        verify(dataSource).getPassword(argThat(equalToIgnoringCase(playerName)));
        if (rehash) {
            verify(pluginManager, times(2)).callEvent(any(PasswordEncryptionEvent.class));
            verify(method).comparePassword(clearTextPass, password, playerLowerCase);
            verify(dataSource).updatePassword(playerLowerCase, newPassword);
        } else {
            verify(dataSource, never()).updatePassword(anyString(), any(HashedPassword.class));
        }
    }

    @Test
    void shouldTryLegacyMethodsAndFail() {
        HashedPassword password = new HashedPassword("hashNotMatchingAnyMethod", "someBogusSalt");
        String playerName = "asfd";
        String clearTextPass = "someInvalidPassword";
        given(dataSource.getPassword(playerName)).willReturn(password);
        given(method.comparePassword(clearTextPass, password, playerName)).willReturn(false);
        withAlgorithms(HashAlgorithm.MD5, HashAlgorithm.DOUBLEMD5, HashAlgorithm.JOOMLA,
            HashAlgorithm.SMF, HashAlgorithm.SHA256);
        passwordSecurity.reload();

        boolean result = passwordSecurity.comparePassword(clearTextPass, playerName);

        assertThat(result, equalTo(false));
        verify(dataSource, never()).updatePassword(anyString(), any(HashedPassword.class));
    }

    @Test
    void shouldHashPassword() {
        String password = "MyP@ssword";
        String username = "theUserInTest";
        String usernameLowerCase = username.toLowerCase(Locale.ROOT);
        HashedPassword hashedPassword = new HashedPassword("$T$est#Hash", "__someSalt__");
        given(method.computeHash(password, usernameLowerCase)).willReturn(hashedPassword);
        given(settings.getProperty(SecuritySettings.PASSWORD_HASH)).willReturn(HashAlgorithm.JOOMLA);
        passwordSecurity.reload();

        HashedPassword result = passwordSecurity.computeHash(password, username);

        assertThat(result, equalTo(hashedPassword));
        // Check that an event was fired twice: once on test setup, and once because we called reload()
        verify(pluginManager, times(2)).callEvent(any(PasswordEncryptionEvent.class));
        assertThat(Joomla.class.equals(caughtClassInEvent), equalTo(true));
    }

    @Test
    void shouldSkipCheckIfMandatorySaltIsUnavailable() {
        String password = "?topSecretPass\\";
        String username = "someone12";
        HashedPassword hashedPassword = new HashedPassword("~T!est#Hash");
        given(method.hasSeparateSalt()).willReturn(true);
        given(settings.getProperty(SecuritySettings.PASSWORD_HASH)).willReturn(HashAlgorithm.SHA256);
        passwordSecurity.reload();

        boolean result = passwordSecurity.comparePassword(password, hashedPassword, username);

        assertThat(result, equalTo(false));
        verify(dataSource, never()).getAuth(anyString());
        // Check that an event was fired twice: once on test setup, and once because we called reload()
        verify(pluginManager, times(2)).callEvent(any(PasswordEncryptionEvent.class));
        verify(method, never()).comparePassword(anyString(), any(HashedPassword.class), anyString());
    }

    @Test
    void shouldReloadSettings() {
        withAlgorithms(HashAlgorithm.MD5, HashAlgorithm.CUSTOM, HashAlgorithm.BCRYPT);
        reset(pluginManager); // reset behavior when the event is emitted to check that we create an instance of Md5.java

        passwordSecurity.reload();

        assertThat(ReflectionTestUtils.getFieldValue(PasswordSecurity.class, passwordSecurity, "encryptionMethod"),
            instanceOf(Md5.class));
        Set<HashAlgorithm> legacyHashesSet = newHashSet(HashAlgorithm.CUSTOM, HashAlgorithm.BCRYPT);
        assertThat(ReflectionTestUtils.getFieldValue(PasswordSecurity.class, passwordSecurity, "legacyAlgorithms"),
            equalTo(legacyHashesSet));
    }
}