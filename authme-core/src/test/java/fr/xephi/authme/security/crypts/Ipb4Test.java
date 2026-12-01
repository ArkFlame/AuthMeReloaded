package fr.xephi.authme.security.crypts;

import org.junit.jupiter.api.Test;

import static fr.xephi.authme.AuthMeMatchers.stringWithLength;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Test for {@link Ipb4}.
 */
class Ipb4Test extends AbstractEncryptionMethodTest {

    private static final Ipb4 HASH_METHOD = new Ipb4();

    /** Known hashes; bcrypt stores the salt inside the hash, so it need not be listed a second time. */
    private static final HashedPassword[] KNOWN_HASHES = {
        hashWithSaltFromHash("$2a$13$leEvXu77OIwPwNvtZIJvaeAx8EItGHuR3nIlq8416g0gXeJaQdrr2"),  //password
        hashWithSaltFromHash("$2a$13$xyTTP9zhQQtRRKIJPv5AuuOGJ6Ni9FLbDhcuIAcPjt3XzCxIWe3Uu"),  //PassWord1
        hashWithSaltFromHash("$2a$13$rGBrqErm9DZyzbxIGHlgf.xfA15/4d5Ay/TK.3y9lG3AljcoG9Lsi"),  //&^%te$t?Pw@_
        hashWithSaltFromHash("$2a$13$18dKXZLoGpeHHL81edM9HuipiUcMjn5VDJHlxwRUMRXfJ1b.ZQrJ.")  //âË_3(íù*
    };

    Ipb4Test() {
        super(HASH_METHOD, KNOWN_HASHES[0], KNOWN_HASHES[1], KNOWN_HASHES[2], KNOWN_HASHES[3]);
    }

    private static HashedPassword hashWithSaltFromHash(String hash) {
        return new HashedPassword(hash, hash.substring(7, 29));
    }

    @Test
    void shouldCreateHashesWith2aAndCostFactor13() {
        HashedPassword result = HASH_METHOD.computeHash("test", "name");

        assertThat(result.getHash(), startsWith("$2a$13$"));
        assertThat(result.getSalt(), stringWithLength(22));
    }

    @Test
    void shouldThrowForInvalidSalt() {
        try {
            HASH_METHOD.computeHash("pass", "invalid salt", "name");

            fail("Expected exception to be thrown");
        } catch (IllegalStateException e) {
            assertThat(e.getMessage(), containsString("Cannot parse hash with salt"));
        }
    }
}
