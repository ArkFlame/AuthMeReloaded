package fr.xephi.authme.proxy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Startup check for the proxy shared secret that signs perform.login messages. A missing, placeholder,
 * short or single-character secret would let anyone who can reach a backend forge a login, so callers
 * must treat a reported problem as fail-closed: such messages are rejected.
 */
public final class ProxySharedSecretValidator {

    /** Minimum length of a secret. Generated secrets have 64 hex characters. */
    public static final int MIN_LENGTH = 16;

    private static final Set<String> PLACEHOLDERS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        "change-me", "change_me", "changeme", "your-secret", "your-secret-here", "secret", "password",
        "example", "placeholder", "todo")));

    private ProxySharedSecretValidator() {
    }

    /**
     * Describes why the secret must not be used.
     *
     * @param secret the configured secret, may be null
     * @return the problem as a short phrase, or {@code null} if the secret is acceptable
     */
    public static String findProblem(String secret) {
        if (secret == null || secret.trim().isEmpty()) {
            return "is not set";
        }
        String trimmed = secret.trim();
        if (PLACEHOLDERS.contains(trimmed.toLowerCase(Locale.ROOT))) {
            return "is a placeholder value";
        }
        if (trimmed.length() < MIN_LENGTH) {
            return "is shorter than " + MIN_LENGTH + " characters";
        }
        if (trimmed.chars().distinct().count() == 1) {
            return "repeats a single character";
        }
        return null;
    }

    /**
     * Builds human-readable startup errors for the given configuration value.
     *
     * @param propertyPath the configuration key, used in the message
     * @param secret the configured secret, may be null
     * @return the errors; empty if the secret is acceptable
     */
    public static List<String> validate(String propertyPath, String secret) {
        String problem = findProblem(secret);
        if (problem == null) {
            return new ArrayList<>();
        }
        List<String> errors = new ArrayList<>(1);
        errors.add("Invalid value for '" + propertyPath + "': " + problem
            + ". Use the same secret on the proxy and every backend server.");
        return errors;
    }
}
