package fr.xephi.authme.command.executable;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

/**
 * Test for {@link CommandArguments}.
 */
class CommandArgumentsTest {

    @Test
    void shouldReturnArgumentAtIndex() {
        assertThat(CommandArguments.getOrNull(Arrays.asList("name", "value"), 1), equalTo("value"));
    }

    @Test
    void shouldReturnNullForNullListOrNegativeIndex() {
        assertThat(CommandArguments.getOrNull(null, 0), nullValue());
        assertThat(CommandArguments.getOrNull(Collections.singletonList("name"), -1), nullValue());
    }

    @Test
    void shouldReturnNullForMissingArgument() {
        assertThat(CommandArguments.getOrNull(Collections.emptyList(), 0), nullValue());
        assertThat(CommandArguments.getOrNull(Collections.singletonList("name"), 1), nullValue());
    }

    @Test
    void shouldReturnNullForNullOrBlankArgument() {
        assertThat(CommandArguments.getOrNull(Arrays.asList(null, ""), 0), nullValue());
        assertThat(CommandArguments.getOrNull(Arrays.asList("name", " \t "), 1), nullValue());
    }
}
