package fr.xephi.authme.data;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Shared helpers for tests of cross-thread behavior (concurrent calls and volatile config state).
 */
public final class ConcurrentTestSupport {

    private ConcurrentTestSupport() {
    }

    /**
     * Runs {@code action} on {@code threadCount} threads released at the same instant and returns
     * the number of threads for which it returned {@code true}.
     *
     * @param threadCount number of concurrent callers
     * @param action the action to invoke on each thread
     * @return how many invocations returned {@code true}
     */
    public static int countAccepted(int threadCount, BooleanSupplier action) throws Exception {
        List<Boolean> results = runConcurrently(threadCount, () -> action.getAsBoolean());
        int accepted = 0;
        for (boolean result : results) {
            if (result) {
                ++accepted;
            }
        }
        return accepted;
    }

    /**
     * Runs {@code action} on {@code threadCount} threads released at the same instant and returns
     * every result in submission order.
     *
     * @param threadCount number of concurrent callers
     * @param action the action to invoke on each thread
     * @param <T> result type
     * @return the result of each invocation
     */
    public static <T> List<T> runConcurrently(int threadCount, Supplier<T> action) throws Exception {
        CyclicBarrier ready = new CyclicBarrier(threadCount + 1);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        List<Future<T>> results = new ArrayList<>(threadCount);
        try {
            for (int i = 0; i < threadCount; i++) {
                results.add(executor.submit(() -> {
                    ready.await();
                    return action.get();
                }));
            }
            ready.await();

            List<T> values = new ArrayList<>(threadCount);
            for (Future<T> result : results) {
                values.add(result.get(5, TimeUnit.SECONDS));
            }
            return values;
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Asserts that the named fields are {@code volatile} so that writes from a config thread are
     * visible to readers on other threads.
     *
     * @param clazz class declaring the fields
     * @param names names of the fields to check
     */
    public static void assertFieldsAreVolatile(Class<?> clazz, String... names) throws NoSuchFieldException {
        for (String name : names) {
            Field field = clazz.getDeclaredField(name);
            assertThat(clazz.getSimpleName() + "." + name + " must be volatile for cross-thread visibility",
                Modifier.isVolatile(field.getModifiers()), equalTo(true));
        }
    }
}
