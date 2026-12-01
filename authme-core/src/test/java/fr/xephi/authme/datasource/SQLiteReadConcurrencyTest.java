package fr.xephi.authme.datasource;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.DatabaseSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalToIgnoringCase;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;

/**
 * Verifies that a file-backed {@link SQLite} instance serves point lookups from its dedicated read-only
 * connection while another thread holds either the write monitor or the bulk-scan lock.
 */
class SQLiteReadConcurrencyTest {

    @TempDir
    Path dataFolder;

    private SQLite sqLite;

    @BeforeAll
    static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @BeforeEach
    void createDatabase() throws Exception {
        Settings settings = mockSettings();
        given(settings.getProperty(DatabaseSettings.MYSQL_DATABASE)).willReturn("sqlite-concurrency");
        given(settings.getProperty(DatabaseSettings.MYSQL_TABLE)).willReturn("authme");
        sqLite = new SQLite(settings, dataFolder.toFile());
        assertTrue(sqLite.saveAuth(PlayerAuth.builder().name("Alice")
            .password(new HashedPassword("hash", "salt")).build()));
    }

    @AfterEach
    void closeDatabase() {
        sqLite.closeConnection();
    }

    @Test
    void lookupRunsWhileAnotherThreadHoldsTheWriteMonitor() throws Exception {
        assertLookupCompletesWhileHolding(sqLite);
    }

    @Test
    void lookupRunsWhileAnotherThreadHoldsTheScanLock() throws Exception {
        assertLookupCompletesWhileHolding(lock("scanLock"));
    }

    @Test
    void writesStillSucceedAfterConcurrentReads() {
        assertThat(sqLite.isAuthAvailable("Alice"), is(true));
        assertThat(sqLite.saveAuth(PlayerAuth.builder().name("Bob").build()), is(true));

        assertThat(sqLite.getAuth("Alice").getNickname(), equalToIgnoringCase("Alice"));
        assertThat(sqLite.getAllAuths(), hasSize(2));
    }

    private void assertLookupCompletesWhileHolding(Object lock) throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> holder = executor.submit(() -> {
                synchronized (lock) {
                    locked.countDown();
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            });
            assertTrue(locked.await(5, TimeUnit.SECONDS), "holder did not acquire the lock");

            Future<PlayerAuth> lookup = executor.submit(() -> sqLite.getAuth("Alice"));
            PlayerAuth auth = lookup.get(5, TimeUnit.SECONDS);
            assertThat(auth, notNullValue());
            assertThat(auth.getNickname(), equalToIgnoringCase("Alice"));

            release.countDown();
            holder.get(5, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    private Object lock(String fieldName) throws Exception {
        Field field = SQLite.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(sqLite);
    }
}
