package tools.messages;

import fr.xephi.authme.message.MessagePathHelper;
import fr.xephi.authme.message.MessageKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import tools.utils.AutoToolTask;
import tools.utils.ToolsConstants;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Task to add English messages as javadoc comment to each MessageKey enum entry.
 */
public class AddJavaDocToMessageEnumTask implements AutoToolTask {

    private static final String MESSAGES_FILE =
        ToolsConstants.MAIN_RESOURCES_ROOT + MessagePathHelper.DEFAULT_MESSAGES_FILE;
    private static final Pattern COLOR_CODE_PATTERN = Pattern.compile("&[0-9a-f]");

    @Override
    public void executeDefault() {
        FileConfiguration configuration = YamlConfiguration.loadConfiguration(new File(MESSAGES_FILE));

        List<String> entries = new ArrayList<>();
        for (MessageKey entry : MessageKey.values()) {
            String tags = entry.getTags().length == 0
                ? ""
                : ", \"" + String.join("\", \"", entry.getTags()) + "\"";

            entries.add("/** " + getMessageForJavaDoc(configuration, entry) + " */"
                + "\n\t" + entry.name() + "(\"" + entry.getKey() + "\"" + tags + ")");
        }

        System.out.println("\t" + String.join(",\n\n\t", entries) + ";");
    }

    @Override
    public String getTaskName() {
        return "addJavaDocToMessageEnum";
    }

    public static String getMessageForJavaDoc(FileConfiguration configuration, MessageKey key) {
        String message = configuration.getString(key.getKey());
        if (message == null) {
            return "";
        }
        return COLOR_CODE_PATTERN.matcher(message).replaceAll("")
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;");
    }
}
