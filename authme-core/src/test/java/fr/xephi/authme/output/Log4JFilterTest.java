package fr.xephi.authme.output;

import org.apache.logging.log4j.core.Filter.Result;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.message.Message;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static fr.xephi.authme.output.LogFilterTestData.NORMAL_COMMAND;
import static fr.xephi.authme.output.LogFilterTestData.OTHER_COMMAND;
import static fr.xephi.authme.output.LogFilterTestData.SENSITIVE_COMMAND;
import static fr.xephi.authme.output.LogFilterTestData.mockLogEvent;
import static fr.xephi.authme.output.LogFilterTestData.mockMessage;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link Log4JFilter}.
 */
class Log4JFilterTest {

    private final Log4JFilter log4JFilter = new Log4JFilter();

    private static Stream<Arguments> messagesAndResults() {
        return Stream.of(
            Arguments.of(SENSITIVE_COMMAND, Result.DENY),
            Arguments.of(NORMAL_COMMAND, Result.NEUTRAL),
            Arguments.of(OTHER_COMMAND, Result.NEUTRAL),
            Arguments.of((String) null, Result.NEUTRAL));
    }

    @ParameterizedTest(name = "LogEvent: {0}")
    @MethodSource("messagesAndResults")
    void shouldFilterLogEventByMessage(String message, Result expected) {
        LogEvent event = mockLogEvent(message);

        assertThat(log4JFilter.filter(event), equalTo(expected));
    }

    @Test
    void shouldReturnNeutralForNullLogEvent() {
        assertThat(log4JFilter.filter(null), equalTo(Result.NEUTRAL));
    }

    @Test
    void shouldFilterParameterizedStringMessage() {
        assertThat(log4JFilter.filter(null, null, null, "{} issued server command: /login test test", "User"),
            equalTo(Result.DENY));
    }

    @ParameterizedTest(name = "String: {0}")
    @MethodSource("messagesAndResults")
    void shouldFilterStringMessage(String message, Result expected) {
        assertThat(log4JFilter.filter(null, null, null, message), equalTo(expected));
    }

    @ParameterizedTest(name = "Object: {0}")
    @MethodSource("messagesAndResults")
    void shouldFilterObjectMessage(String message, Result expected) {
        assertThat(log4JFilter.filter(null, null, null, (Object) message, new Exception()), equalTo(expected));
    }

    @ParameterizedTest(name = "Message: {0}")
    @MethodSource("messagesAndResults")
    void shouldFilterMessageObject(String message, Result expected) {
        Message formatted = mockMessage(message);

        assertThat(log4JFilter.filter(null, null, null, formatted, new Exception()), equalTo(expected));
    }
}
