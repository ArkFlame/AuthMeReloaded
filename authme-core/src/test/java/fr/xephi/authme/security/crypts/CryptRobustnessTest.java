package fr.xephi.authme.security.crypts;

import fr.xephi.authme.TestHelper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static fr.xephi.authme.security.HashUtils.md5;
import static fr.xephi.authme.security.HashUtils.sha256;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;

/**
 * Focused regression tests for malformed-hash handling and hash layouts in the crypts package.
 */
class CryptRobustnessTest {

    @BeforeAll
    static void setupLogger() {
        TestHelper.setupLogger();
    }

    @Test
    void shouldRejectMalformedPbkdf2Hashes() {
        Pbkdf2 method = new Pbkdf2(CryptTestSettings.withPbkdf2Rounds(4128));
        assertThat(method.comparePassword("pw", new HashedPassword("pbkdf2_sha256$4128$salt$zzzz"), ""), is(false));
        assertThat(method.comparePassword("pw", new HashedPassword(null), ""), is(false));
    }

    @Test
    void shouldRejectMalformedBase64Pbkdf2Hashes() {
        Pbkdf2Base64 base64 = new Pbkdf2Base64(CryptTestSettings.withPbkdf2Rounds(4128));
        assertThat(base64.comparePassword("pw", new HashedPassword("pbkdf2$4128$!!!$YWJj"), ""), is(false));
        Pbkdf2Django django = new Pbkdf2Django();
        assertThat(django.comparePassword("pw", new HashedPassword("pbkdf2_sha256$15000$salt$!!!!"), ""), is(false));
    }

    @Test
    void shouldRejectMalformedArgon2Parameters() {
        Argon2 method = new Argon2();
        assertThat(method.comparePassword("pw",
            new HashedPassword("$argon2i$v=19$m,t=2,p=1$c2FsdA$aGFzaA"), ""), is(false));
        assertThat(method.comparePassword("pw",
            new HashedPassword("$argon2i$v=19$m=x,t=2,p=1$c2FsdA$aGFzaA"), ""), is(false));
        assertThat(method.comparePassword("pw", new HashedPassword(null), ""), is(false));
    }

    @Test
    void shouldRejectTruncatedWordpressSettings() {
        Wordpress method = new Wordpress();
        assertThat(method.comparePassword("pw", new HashedPassword("$P$"), ""), is(false));
        assertThat(method.comparePassword("pw", new HashedPassword("$P$abcdefgh"), ""), is(false));
        assertThat(method.comparePassword("pw", new HashedPassword(null), ""), is(false));
    }

    @Test
    void shouldRejectNullHashesWithoutExceptions() {
        HashedPassword nullHash = new HashedPassword(null);
        assertThat(new Sha256().comparePassword("pw", nullHash, "player"), is(false));
        assertThat(new Joomla().comparePassword("pw", nullHash, "player"), is(false));
        assertThat(new PhpBB().comparePassword("pw", nullHash, "player"), is(false));
        assertThat(new Wbb4().comparePassword("pw", nullHash, "player"), is(false));
        assertThat(new Wordpress68().comparePassword("pw", nullHash, "player"), is(false));
        assertThat(BCryptHasher.comparePassword("pw", null), is(false));
    }

    @Test
    void shouldKeepPrefixedHashLayouts() {
        String salt = "0123456789abcdef";
        assertThat(new Sha256().computeHash("pw", salt, "player"),
            equalTo("$SHA$" + salt + "$" + sha256(sha256("pw") + salt)));
        assertThat(new Md5vB().computeHash("pw", salt, "player"),
            equalTo("$MD5vb$" + salt + "$" + md5(md5("pw") + salt)));
    }
}
