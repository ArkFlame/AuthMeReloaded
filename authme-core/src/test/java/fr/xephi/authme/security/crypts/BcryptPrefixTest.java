package fr.xephi.authme.security.crypts;
import fr.xephi.authme.TestHelper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.stream.Stream;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
/**
 * Verifies the generated hash prefix and cost factor of the bcrypt variants.
 */
class BcryptPrefixTest {
    @BeforeAll
    static void initLogger() {
        TestHelper.setupLogger();
    }
    @ParameterizedTest(name = "{0} uses {1} prefix")
    @MethodSource("bcryptMethods")
    void shouldGenerateWithExpectedPrefixAndCostFactor10(EncryptionMethod method, String expectedPrefix) {
        HashedPassword result = method.computeHash("test", null);
        assertThat(result.getHash(), startsWith(expectedPrefix));
        assertThat(result.getSalt(), nullValue());
    }
    private static Stream<Arguments> bcryptMethods() {
        return Stream.of(
            Arguments.of(new BCrypt2y(), "$2y$10$"),
            Arguments.of(new XfBCrypt(), "$2a$10$"));
    }
}
