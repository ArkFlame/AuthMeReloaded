package fr.xephi.authme.output;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.stream.Stream;

import static fr.xephi.authme.output.LogFilterTestData.NORMAL_COMMAND;
import static fr.xephi.authme.output.LogFilterTestData.REPLACED_COMMAND;
import static fr.xephi.authme.output.LogFilterTestData.SENSITIVE_COMMAND;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Test for {@link ConsoleFilter}.
 */
class ConsoleFilterTest {

    private final ConsoleFilter filter = new ConsoleFilter();

    private static Stream<Arguments> recordsAndExpectedFiltering() {
        return Stream.of(
            Arguments.of(SENSITIVE_COMMAND, true),
            Arguments.of(NORMAL_COMMAND, false),
            Arguments.of((String) null, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("recordsAndExpectedFiltering")
    void shouldFilterRecordsAsExpected(String message, boolean shouldFilter) {
        LogRecord record = mock(LogRecord.class);
        when(record.getMessage()).thenReturn(message);

        boolean result = filter.isLoggable(record);

        assertThat(result, equalTo(true));
        if (shouldFilter) {
            verify(record).setMessage(REPLACED_COMMAND);
        } else {
            verify(record, never()).setMessage(REPLACED_COMMAND);
        }
    }

    @Test
    void shouldRedactRecordWithParameters() {
        LogRecord record = new LogRecord(Level.INFO, "{0} issued server command: /login test test");
        record.setParameters(new Object[]{"User"});

        filter.isLoggable(record);

        assertThat(record.getMessage(), equalTo("User issued an AuthMe command"));
    }
}
