package tools.docs.proxies;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ProxyConfigDocsTask}.
 */
class ProxyConfigDocsTaskTest {

    @Test
    void acceptsSupportedRuntime() {
        assertDoesNotThrow(() -> ProxyConfigDocsTask.checkRuntimeSupport(ProxyConfigDocsTask.MINIMUM_JAVA_FEATURE));
        assertDoesNotThrow(() -> ProxyConfigDocsTask.checkRuntimeSupport(25));
    }

    @Test
    void rejectsRuntimeOlderThanJava21() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> ProxyConfigDocsTask.checkRuntimeSupport(17));

        assertTrue(exception.getMessage().contains("Java 21"), exception.getMessage());
        assertTrue(exception.getMessage().contains("JDK 21+"), exception.getMessage());
    }
}
