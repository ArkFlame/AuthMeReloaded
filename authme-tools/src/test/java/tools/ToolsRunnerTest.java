package tools;

import org.junit.jupiter.api.Test;
import tools.utils.ToolTask;

import java.util.Map;
import java.util.Scanner;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ToolsRunner}.
 */
class ToolsRunnerTest {

    @Test
    void rejectsDuplicateTaskNames() {
        Map<String, ToolTask> tasks = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        ToolsRunner.registerTask(tasks, new NamedTask("checkMessages"));
        ToolsRunner.registerTask(tasks, new NamedTask("verifyHelpTranslations"));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> ToolsRunner.registerTask(tasks, new NamedTask("verifyhelptranslations")));

        assertTrue(exception.getMessage().contains("Duplicate tool task name"), exception.getMessage());
    }

    private static final class NamedTask implements ToolTask {
        private final String name;

        NamedTask(String name) {
            this.name = name;
        }

        @Override
        public String getTaskName() {
            return name;
        }

        @Override
        public void execute(Scanner scanner) {
        }
    }
}
