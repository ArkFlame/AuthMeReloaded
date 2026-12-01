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

    @Test
    void shouldRejectMalformedBcryptSaltWithoutThrowing() {
        // Length- and prefix-valid, but the salt is not BCrypt base64: bcprov throws unless caught.
        String malformed = "$2a$10$" + "!".repeat(22) + "a".repeat(31);
        assertThat(BCryptHasher.comparePassword("pw", malformed), is(false));
    }

    @Test
    void shouldCapBcryptCostAt17() {
        String tail = "a".repeat(53);
        assertThat(BCryptHasher.MAX_COST, equalTo(17));
        assertThat(BCryptHasher.comparePassword("pw", "$2a$18$" + tail), is(false));
        assertThat(BCryptHasher.comparePassword("pw", "$2a$31$" + tail), is(false));
    }

    @Test
    void shouldDispatchPbkdf2VariantsByStoredHashShape() {
        String pbkdf2Hash = "pbkdf2_sha256$10000$b25801311edf"
            + "$093E38B16DFF13FCE5CD64D5D888EE6E0376A3E572FE5DA6749515EA0F384413223A21C464B0BE899E64084D1FFEFD44F2AC768453C87F41B42CC6954C416900";
        String djangoHash = "pbkdf2_sha256$15000$50a7ff2d7e00$t7Qx2CfzMhGEbyCa3Wk5nJvNjj3N+FdxhpwJDerl4Fs=";
        Pbkdf2 pbkdf2 = new Pbkdf2(CryptTestSettings.withPbkdf2Rounds(4128));
        Pbkdf2Django django = new Pbkdf2Django();

        assertThat(pbkdf2.comparePassword("password", new HashedPassword(djangoHash), ""), is(false));
        assertThat(django.comparePassword("password", new HashedPassword(pbkdf2Hash), ""), is(false));
        assertThat(pbkdf2.comparePassword("password", new HashedPassword(pbkdf2Hash), ""), is(true));
        assertThat(django.comparePassword("password", new HashedPassword(djangoHash), ""), is(true));
    }

    @Test
    void shouldDeriveOnceForSharedPbkdf2Prefix() {
        String pbkdf2Hash = "pbkdf2_sha256$10000$b25801311edf"
            + "$093E38B16DFF13FCE5CD64D5D888EE6E0376A3E572FE5DA6749515EA0F384413223A21C464B0BE899E64084D1FFEFD44F2AC768453C87F41B42CC6954C416900";
        String djangoHash = "pbkdf2_sha256$15000$50a7ff2d7e00$t7Qx2CfzMhGEbyCa3Wk5nJvNjj3N+FdxhpwJDerl4Fs=";
        String pbkdf2Field = pbkdf2Hash.substring(pbkdf2Hash.lastIndexOf('$') + 1);
        String djangoField = djangoHash.substring(djangoHash.lastIndexOf('$') + 1);
        // Both variants share the pbkdf2_sha256 prefix, but only the matching hash field shape may run a KDF.
        assertThat(Pbkdf2.isCompatibleHash(pbkdf2Field), is(true));
        assertThat(Pbkdf2.isCompatibleHash(djangoField), is(false));
        assertThat(Pbkdf2Django.isCompatibleHash(djangoField), is(true));
        assertThat(Pbkdf2Django.isCompatibleHash(pbkdf2Field), is(false));
    }

    @Test
    void shouldRejectAbsurdAndBlankPbkdf2Fields() {
        Pbkdf2 method = new Pbkdf2(CryptTestSettings.withPbkdf2Rounds(4128));
        // An unbounded iteration count would keep the verification busy for years.
        assertThat(method.comparePassword("pw",
            new HashedPassword("pbkdf2_sha256$2147483647$salt$zzzz"), ""), is(false));
        assertThat(method.comparePassword("pw", new HashedPassword("pbkdf2_sha256$0$salt$zzzz"), ""), is(false));
        assertThat(method.comparePassword("pw", new HashedPassword("pbkdf2_sha256$4128$$zzzz"), ""), is(false));
        assertThat(method.comparePassword("pw", new HashedPassword("pbkdf2_sha256$4128$salt$"), ""), is(false));
        assertThat(method.comparePassword("pw",
            new HashedPassword("pbkdf2_sha256$4128$" + "a".repeat(AbstractPbkdf2.MAX_PART_LENGTH + 1) + "$zzzz"),
            ""), is(false));
    }

    @Test
    void shouldRejectAbsurdArgon2Parameters() {
        Argon2 method = new Argon2();
        assertThat(method.comparePassword("pw",
            new HashedPassword("$argon2i$v=19$m=2147483647,t=2,p=1$c2FsdA$aGFzaA"), ""), is(false));
        assertThat(method.comparePassword("pw",
            new HashedPassword("$argon2i$v=19$m=65536,t=999,p=1$c2FsdA$aGFzaA"), ""), is(false));
        assertThat(method.comparePassword("pw",
            new HashedPassword("$argon2i$v=19$m=65536,t=2,p=999$c2FsdA$aGFzaA"), ""), is(false));
        assertThat(method.comparePassword("pw",
            new HashedPassword("$argon2i$v=19$m=65536,t=2$c2FsdA$aGFzaA"), ""), is(false));
        // Known vector must still verify after the bounds were added.
        assertThat(method.comparePassword("password", new HashedPassword(
            "$argon2i$v=19$m=65536,t=2,p=1$dOP8NiXsPTcMgzI4Z8Rbew$ShdowtoTEWTL5UTFz1UgQOigb9JOlm4ZxWPA6WbIeUw"),
            ""), is(true));
    }

    @Test
    void shouldRejectInvalidBcryptCostAndVersion() {
        String tail = "a".repeat(53); // 60 characters in total: "$2a$NN$" + 53
        assertThat(BCryptHasher.comparePassword("pw", "$2a$99$" + tail), is(false));
        assertThat(BCryptHasher.comparePassword("pw", "$2a$xy$" + tail), is(false));
        assertThat(BCryptHasher.comparePassword("pw", "$2x$10$" + tail), is(false));
        assertThat(BCryptHasher.comparePassword("pw", "$2a10$$" + tail), is(false));
        assertThat(BCryptHasher.comparePassword("password",
            "$2a$10$6iATmYgwJVc3YONhVcZFve3Cfb5GnwvKhJ20r.hMjmcNkIT9.Uh9K"), is(true));
    }

    @Test
    void shouldRejectAbsurdPhpassIterationCounts() {
        String countChar = String.valueOf(PhpassCodec.ITOA64.charAt(30)); // 2^30 rounds
        assertThat(new Wordpress().comparePassword("pw",
            new HashedPassword("$P$" + countChar + "12345678abcdefghijklmnopqrst"), ""), is(false));
        assertThat(new PhpBB().comparePassword("pw",
            new HashedPassword("$H$" + countChar + "12345678abcdefghijklmnopqrstuv"), ""), is(false));
        assertThat(new Wordpress().comparePassword("password",
            new HashedPassword("$P$B9wyjxuU4yrfjnnHNGSzH9ti9CC0Os1"), ""), is(true));
    }

    @Test
    void shouldRejectEmptyPasswordBeforeHashing() {
        HashedPassword anyHash = new HashedPassword("anything");
        assertThat(new Md5().comparePassword("", anyHash, "player"), is(false));
        assertThat(new Sha256().comparePassword("", anyHash, "player"), is(false));
        assertThat(new Salted2Md5(CryptTestSettings.withDoubleMd5SaltLength(8))
            .comparePassword("", anyHash, "player"), is(false));
        assertThat(new CrazyCrypt1().comparePassword("", anyHash, "player"), is(false));
        assertThat(new Joomla().comparePassword("", anyHash, "player"), is(false));
        assertThat(new Wbb4().comparePassword("", anyHash, "player"), is(false));
        assertThat(new Wordpress68().comparePassword("", anyHash, "player"), is(false));
        assertThat(new Smf().comparePassword("", anyHash, "player"), is(false));
        assertThat(new Ipb4().comparePassword("", anyHash, "player"), is(false));
        assertThat(new TwoFactor().comparePassword("", anyHash, "player"), is(false));
        assertThat(new Wordpress().comparePassword("", anyHash, "player"), is(false));
        assertThat(new PhpBB().comparePassword("", anyHash, "player"), is(false));
        assertThat(new BCrypt2y().comparePassword("", anyHash, "player"), is(false));
        assertThat(new Pbkdf2(CryptTestSettings.withPbkdf2Rounds(4128))
            .comparePassword("", anyHash, "player"), is(false));
        assertThat(new Argon2().comparePassword("", anyHash, "player"), is(false));
        assertThat(BCryptHasher.comparePassword("", "$2a$10$6iATmYgwJVc3YONhVcZFve3Cfb5GnwvKhJ20r.hMjmcNkIT9.Uh9K"),
            is(false));
    }
}
