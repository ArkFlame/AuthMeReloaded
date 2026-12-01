package fr.xephi.authme.util.expiring;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Set whose entries expire after a configurable amount of time; an expired entry behaves as if
 * absent. Expired entries are cleared lazily on access or via {@link #removeExpiredEntries()}.
 * Adding an entry that is already present resets its expiration.
 *
 * @param <E> the type of the entries
 */
public class ExpiringSet<E> extends AbstractExpiring<E, Long> {

    private static final Duration UNKNOWN_EXPIRATION = new Duration(-1, TimeUnit.SECONDS);

    /**
     * Constructor.
     *
     * @param duration the duration of time after which entries expire
     * @param unit the time unit in which {@code duration} is expressed
     */
    public ExpiringSet(long duration, TimeUnit unit) {
        super(duration, unit);
    }

    /** Package-private so tests can drive time without sleeping. */
    ExpiringSet(long duration, TimeUnit unit, LongSupplier clock) {
        super(duration, unit, clock);
    }

    /** Adds an entry to the set, resetting the expiration if it is already present. */
    public void add(E entry) {
        getEntries().put(entry, now() + getExpirationMillis());
    }

    /** Returns whether this set contains the given entry, if it hasn't expired. */
    public boolean contains(E entry) {
        Long expiration = getEntries().get(entry);
        if (expiration == null) {
            return false;
        }
        if (isExpired(expiration, now())) {
            getEntries().remove(entry, expiration);
            return false;
        }
        return true;
    }

    /** Removes the given entry from the set (if present). */
    public void remove(E entry) {
        getEntries().remove(entry);
    }

    /** Removes all entries from the set. */
    public void clear() {
        getEntries().clear();
    }

    /** Removes all entries which have expired from the internal structure. */
    public void removeExpiredEntries() {
        long currentTime = now();
        getEntries().entrySet().removeIf(entry -> isExpired(entry.getValue(), currentTime));
    }

    /**
     * Returns the duration of the entry until it expires (provided it is not removed or re-added).
     * If the entry does not exist, or has expired, a duration of -1 seconds is returned.
     *
     * @param entry the entry whose duration before it expires should be returned
     * @return duration the entry will remain in the set (if there are not modifications)
     */
    public Duration getExpiration(E entry) {
        Long expiration = getEntries().get(entry);
        if (expiration != null) {
            long currentTime = now();
            if (!isExpired(expiration, currentTime)) {
                return Duration.createWithSuitableUnit(expiration - currentTime, TimeUnit.MILLISECONDS);
            }
            getEntries().remove(entry, expiration);
        }
        return UNKNOWN_EXPIRATION;
    }
}
