package fr.xephi.authme.util;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/**
 * A thread-safe interval counter, allows to detect if an event happens more than 'threshold' times
 * in the given 'interval'.
 */
public class AtomicIntervalCounter {
    private final int threshold;
    private final int interval;
    private final LongSupplier clock;
    private final AtomicReference<State> state = new AtomicReference<>(State.EMPTY);

    /**
     * Constructs a new counter.
     *
     * @param threshold the threshold value of the counter.
     * @param interval the counter interval in milliseconds.
     */
    public AtomicIntervalCounter(int threshold, int interval) {
        this(threshold, interval, System::currentTimeMillis);
    }

    /**
     * Constructs a new counter with an explicit clock for deterministic tests.
     *
     * @param threshold the threshold value of the counter.
     * @param interval the counter interval in milliseconds.
     * @param clock supplies the current time in milliseconds on every call.
     */
    AtomicIntervalCounter(int threshold, int interval, LongSupplier clock) {
        this.threshold = threshold;
        this.interval = interval;
        this.clock = clock;
    }

    /**
     * Resets the counter count.
     */
    public void reset() {
        // Replacing the reference also invalidates any handle() that read a previous state
        state.set(State.EMPTY);
    }

    /**
     * Increments the counter and returns true if the current count has reached the threshold value
     * in the given interval, this will also reset the count value.
     *
     * @return true if the count has reached the threshold value.
     */
    public boolean handle() {
        while (true) {
            long now = clock.getAsLong();
            State current = state.get();
            int count = now - current.lastInsert > interval ? 1 : current.count + 1;
            if (count > threshold) {
                if (state.compareAndSet(current, State.EMPTY)) {
                    return true;
                }
            } else if (state.compareAndSet(current, new State(count, now))) {
                return false;
            }
        }
    }

    /** Immutable counter state; both fields must change in one CAS to keep the interval exact. */
    private static final class State {
        private static final State EMPTY = new State(0, 0);

        private final int count;
        private final long lastInsert;

        private State(int count, long lastInsert) {
            this.count = count;
            this.lastInsert = lastInsert;
        }
    }
}
