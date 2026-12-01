package fr.xephi.authme.data.captcha;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

/**
 * Test for {@link CaptchaCodeStorage}.
 */
class CaptchaCodeStorageTest {

    @Test
    void shouldGenerateOnlyOneCodeForConcurrentRequests() throws Exception {
        // given
        CaptchaCodeStorage storage = new CaptchaCodeStorage(30, 12);
        int threadCount = 8;
        CyclicBarrier ready = new CyclicBarrier(threadCount + 1);

        // when
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        List<Future<String>> results = new ArrayList<>(threadCount);
        try {
            for (int i = 0; i < threadCount; i++) {
                results.add(executor.submit(() -> {
                    ready.await();
                    return storage.getCodeOrGenerateNew("Bobby");
                }));
            }
            ready.await();

            // then
            String expected = results.get(0).get(5, TimeUnit.SECONDS);
            for (Future<String> result : results) {
                assertThat(result.get(5, TimeUnit.SECONDS), equalTo(expected));
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldNotReuseExpiredCode() {
        // given
        CaptchaCodeStorage storage = new CaptchaCodeStorage(30, 16);
        storage.setExpirationInMinutes(-1);

        // when
        String first = storage.getCodeOrGenerateNew("Bobby");
        String second = storage.getCodeOrGenerateNew("Bobby");

        // then
        assertThat(first.length(), equalTo(16));
        assertThat(second, not(equalTo(first)));
    }
}
