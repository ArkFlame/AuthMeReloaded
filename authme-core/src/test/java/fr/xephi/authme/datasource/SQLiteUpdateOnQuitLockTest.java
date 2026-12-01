package fr.xephi.authme.datasource;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.BDDMockito.given;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that {@link SQLite#updateOnQuit(PlayerAuth)} holds the single-connection monitor, like all
 * other SQLite operations. The method is reached from an async listener, so running it outside the
 * monitor would allow it to interleave statements with main-thread queries on the same connection.
 */
class SQLiteUpdateOnQuitLockTest {

    @Test
    void shouldSynchronizeUpdateOnQuit() throws NoSuchMethodException {
        Method method = SQLite.class.getMethod("updateOnQuit", PlayerAuth.class);
        assertThat(Modifier.isSynchronized(method.getModifiers()), is(true));
    }

    @Test
    void shouldNotRunUpdateOnQuitWhileAnotherOperationHoldsTheMonitor() throws Exception {
        GatedConnection gate = new GatedConnection();
        Settings settings = mockSettings();
        given(settings.getProperty(DatabaseSettings.MYSQL_DATABASE)).willReturn("sqlite-test");
        given(settings.getProperty(DatabaseSettings.MYSQL_TABLE)).willReturn("authme");
        SQLite sqLite = new SQLite(settings, null, gate.connection());
        PlayerAuth auth = PlayerAuth.builder().name("player").build();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> update = executor.submit(() -> {
                gate.updateThread = Thread.currentThread();
                sqLite.updateOnQuit(auth);
            });
            assertTrue(gate.updateEntered.await(5, TimeUnit.SECONDS),
                "updateOnQuit should have reached the connection");

            Future<?> other = executor.submit(() -> sqLite.getAuth("player"));
            // While updateOnQuit is blocked on its JDBC call, a synchronized sibling must not enter the
            // proxy. Should it enter, the connection operations overlap and a single-connection SQLite
            // driver would be used from two threads at once.
            assertFalse(gate.otherEntered.await(250, TimeUnit.MILLISECONDS),
                "another operation entered while updateOnQuit was running");

            gate.releaseUpdate.countDown();
            update.get(5, TimeUnit.SECONDS);
            other.get(5, TimeUnit.SECONDS);
            assertFalse(gate.overlap.get(), "connection calls overlapped");
        } finally {
            gate.releaseUpdate.countDown();
            executor.shutdownNow();
        }
    }

    /**
     * Connection proxy that blocks the thread calling {@code updateOnQuit} inside its first JDBC call and
     * records whether any other thread reaches the connection while that call is still running.
     */
    private static final class GatedConnection implements InvocationHandler {

        final CountDownLatch updateEntered = new CountDownLatch(1);
        final CountDownLatch releaseUpdate = new CountDownLatch(1);
        final CountDownLatch otherEntered = new CountDownLatch(1);
        final AtomicBoolean updateInside = new AtomicBoolean();
        final AtomicBoolean overlap = new AtomicBoolean();
        volatile Thread updateThread;

        Connection connection() {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if ("toString".equals(name)) {
                return "GatedConnection";
            } else if ("hashCode".equals(name)) {
                return System.identityHashCode(proxy);
            } else if ("equals".equals(name)) {
                return proxy == args[0];
            }

            if (Thread.currentThread() == updateThread) {
                updateInside.set(true);
                updateEntered.countDown();
                try {
                    releaseUpdate.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    updateInside.set(false);
                }
            } else {
                if (updateInside.get()) {
                    overlap.set(true);
                }
                otherEntered.countDown();
            }
            throw new SQLException("Connection call blocked by test");
        }
    }
}
