package tools.messages;

import com.google.common.collect.Lists;
import fr.xephi.authme.message.MessageKey;
import tools.utils.AutoToolTask;
import tools.utils.FileIoUtils;
import tools.utils.ToolsConstants;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import static java.util.Arrays.asList;

/**
 * Task which checks for {@link MessageKey} usages.
 */
public class CheckMessageKeyUsages implements AutoToolTask {

    private static final Predicate<File> SHOULD_CHECK_FILE =
        file -> file.getName().endsWith(".java") && !file.getName().endsWith("MessageKey.java");

    /** Compiled usage pattern per key, so prefix keys such as SECOND/SECONDS are not confused. */
    private static final Map<MessageKey, Pattern> USAGE_PATTERNS = new ConcurrentHashMap<>();

    @Override
    public String getTaskName() {
        return "checkMessageUses";
    }

    @Override
    public void executeDefault() {
        List<MessageKey> unusedKeys = findUnusedKeys(new File(ToolsConstants.MAIN_SOURCE_ROOT));
        if (unusedKeys.isEmpty()) {
            System.out.println("No unused MessageKey entries found :)");
        } else {
            System.out.println("Did not find usages for keys:\n- "
                + String.join("\n- ", Lists.transform(unusedKeys, MessageKey::name)));
        }
    }

    /**
     * Returns whether the given source references the given key as an exact token, e.g.
     * {@code MessageKey.SECONDS} does not count as a usage of {@code SECOND}.
     *
     * @param source the Java source to search
     * @param key the key to look for
     * @return true if the source references the key
     */
    public static boolean isUsedInSource(String source, MessageKey key) {
        Pattern pattern = USAGE_PATTERNS.computeIfAbsent(key,
            k -> Pattern.compile("MessageKey\\." + Pattern.quote(k.name()) + "\\b"));
        return pattern.matcher(source).find();
    }

    static List<MessageKey> findUnusedKeys(File sourceFolder) {
        List<MessageKey> keys = new ArrayList<>(asList(MessageKey.values()));

        Consumer<File> fileProcessor = file -> {
            String source = FileIoUtils.readFromFile(file.toPath());
            keys.removeIf(key -> isUsedInSource(source, key));
        };

        walkJavaFileTree(sourceFolder, fileProcessor);
        return keys;
    }

    private static void walkJavaFileTree(File folder, Consumer<File> javaFileConsumer) {
        for (File file : FileIoUtils.listFilesOrThrow(folder)) {
            if (file.isDirectory()) {
                walkJavaFileTree(file, javaFileConsumer);
            } else if (file.isFile() && SHOULD_CHECK_FILE.test(file)) {
                javaFileConsumer.accept(file);
            }
        }
    }
}
