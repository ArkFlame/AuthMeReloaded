package fr.xephi.authme.datasource;

import fr.xephi.authme.data.auth.PlayerAuth;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

/**
 * Verifies that the premium-UUID write keeps using the single write connection's monitor, while the
 * premium-username read is served from a dedicated read-only connection instead of the write monitor.
 */
class SQLitePremiumSynchronizationTest {

    @Test
    void shouldSynchronizePremiumUuidUpdate() throws NoSuchMethodException {
        Method method = SQLite.class.getMethod("updatePremiumUuid", PlayerAuth.class);
        assertThat(Modifier.isSynchronized(method.getModifiers()), is(true));
    }

    @Test
    void shouldNotHoldWriteMonitorForPremiumUsernameRead() throws NoSuchMethodException {
        Method method = SQLite.class.getMethod("getPremiumUsernames");
        assertThat(Modifier.isSynchronized(method.getModifiers()), is(false));
    }
}
