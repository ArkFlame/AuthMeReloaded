package fr.xephi.authme.output;

import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.message.Message;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Shared messages and mocks for the log filter tests.
 */
final class LogFilterTestData {

    static final String SENSITIVE_COMMAND = "User issued server command: /login test test";
    static final String NORMAL_COMMAND = "User issued server command: /motd 2";
    static final String OTHER_COMMAND = "Starting the server... Write /l for logs";
    static final String REPLACED_COMMAND = "User issued an AuthMe command";

    private LogFilterTestData() {
    }

    /** Mocks a {@link Message} that returns the given formatted message. */
    static Message mockMessage(String formattedMessage) {
        Message message = mock(Message.class);
        when(message.getFormattedMessage()).thenReturn(formattedMessage);
        return message;
    }

    /** Mocks a {@link LogEvent} whose message returns the given formatted message. */
    static LogEvent mockLogEvent(String formattedMessage) {
        Message message = mockMessage(formattedMessage);
        LogEvent event = mock(LogEvent.class);
        when(event.getMessage()).thenReturn(message);
        return event;
    }
}
