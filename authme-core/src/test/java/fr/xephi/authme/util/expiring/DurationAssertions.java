package fr.xephi.authme.util.expiring;

import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** Shared assertion for {@link Duration} values in the expiring-collection tests. */
final class DurationAssertions {

    private DurationAssertions() {
    }

    static void assertDuration(Duration duration, long expectedDuration, TimeUnit expectedUnit) {
        assertThat(duration.getTimeUnit(), equalTo(expectedUnit));
        assertThat(duration.getDuration(), equalTo(expectedDuration));
    }
}
