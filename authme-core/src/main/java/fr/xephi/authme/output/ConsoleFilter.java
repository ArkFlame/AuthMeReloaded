package fr.xephi.authme.output;

import java.text.MessageFormat;
import java.util.logging.Filter;
import java.util.logging.LogRecord;

/**
 * Console filter to replace sensitive AuthMe commands with a generic message.
 *
 * @author Xephi59
 */
public class ConsoleFilter implements Filter {

    @Override
    public boolean isLoggable(LogRecord record) {
        if (record == null) {
            return true;
        }
        String message = record.getMessage();
        Object[] parameters = record.getParameters();
        if (message != null && parameters != null && parameters.length > 0) {
            message = MessageFormat.format(message, parameters);
        }
        if (LogFilterHelper.isSensitiveAuthMeCommand(message)) {
            record.setMessage(message.substring(0, message.indexOf(' ')) + " issued an AuthMe command");
        }
        return true;
    }

}
