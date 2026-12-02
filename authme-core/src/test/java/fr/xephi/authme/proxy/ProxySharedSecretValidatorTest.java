package fr.xephi.authme.proxy;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests for {@link ProxySharedSecretValidator}, the startup check for the proxy HMAC secret. */
class ProxySharedSecretValidatorTest {

    private static final String PATH = "Hooks.proxySharedSecret";
    private static final String STRONG = "5f0c2a9e7b1d4386ac92e0f4b7d18a63";

    @Test
    void shouldAcceptStrongGeneratedSecret() {
        assertNull(ProxySharedSecretValidator.findProblem(ProxyMessageSecurity.generateSecret()));
        assertNull(ProxySharedSecretValidator.findProblem(STRONG));
    }

    @Test
    void shouldRejectMissingSecret() {
        assertEquals("is not set", ProxySharedSecretValidator.findProblem(""));
        assertEquals("is not set", ProxySharedSecretValidator.findProblem("   "));
        assertEquals("is not set", ProxySharedSecretValidator.findProblem(null));
    }

    @Test
    void shouldRejectPlaceholderValuesRegardlessOfCase() {
        assertEquals("is a placeholder value", ProxySharedSecretValidator.findProblem("change-me"));
        assertEquals("is a placeholder value", ProxySharedSecretValidator.findProblem("CHANGE-ME"));
        assertEquals("is a placeholder value", ProxySharedSecretValidator.findProblem("your-secret-here"));
    }

    @Test
    void shouldRejectShortSecret() {
        assertEquals("is shorter than 16 characters", ProxySharedSecretValidator.findProblem("test-secret"));
        assertEquals("is shorter than 16 characters",
            ProxySharedSecretValidator.findProblem("0123456789abcde")); // 15 characters
    }

    @Test
    void shouldAcceptSecretAtMinimumLength() {
        assertNull(ProxySharedSecretValidator.findProblem("0123456789abcdef")); // 16 characters
    }

    @Test
    void shouldRejectSecretRepeatingOneCharacter() {
        assertEquals("repeats a single character",
            ProxySharedSecretValidator.findProblem("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"));
    }

    @Test
    void shouldReturnNoErrorsForAcceptableSecret() {
        assertTrue(ProxySharedSecretValidator.validate(PATH, STRONG).isEmpty());
    }

    @Test
    void shouldDescribeProblemWithPropertyPathAndHint() {
        List<String> errors = ProxySharedSecretValidator.validate(PATH, "");

        assertEquals(1, errors.size());
        assertTrue(errors.get(0).startsWith("Invalid value for 'Hooks.proxySharedSecret': is not set"));
        assertTrue(errors.get(0).contains("same secret"));
    }

    @Test
    void shouldReportProblemsOfTheSamePathOnlyOnce() {
        assertFalse(ProxySharedSecretValidator.validate(PATH, "short").isEmpty());
        assertEquals(1, ProxySharedSecretValidator.validate(PATH, "short").size());
    }
}
