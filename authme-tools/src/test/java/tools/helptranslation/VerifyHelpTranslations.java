package tools.helptranslation;

import tools.utils.ToolTask;
import tools.utils.ToolsConstants;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static tools.utils.FileIoUtils.listFilesOrThrow;

/**
 * Verifies the help translations for validity and completeness.
 */
public class VerifyHelpTranslations implements ToolTask {

    private static final Pattern HELP_MESSAGE_PATTERN = Pattern.compile("help_[a-z]{2,7}\\.yml");
    /** Language codes are file name fragments: anything else could escape the messages folder. */
    private static final Pattern LANGUAGE_CODE_PATTERN = Pattern.compile("[a-z]{2,7}");
    private static final String FOLDER = ToolsConstants.MAIN_RESOURCES_ROOT + "messages/";

    @Override
    public String getTaskName() {
        return "verifyHelpTranslations";
    }

    @Override
    public void execute(Scanner scanner) {
        System.out.println("Check specific language file?");
        System.out.println("Enter the language code for a specific file (e.g. 'it' for help_it.yml)");
        System.out.println("Empty line will check all files in the resources messages folder (default)");

        String language = scanner.nextLine();
        if (language.isEmpty()) {
            getHelpTranslations().forEach(this::processFile);
        } else if (!isValidLanguageCode(language)) {
            System.out.println("Invalid language code '" + language
                + "': expected 2 to 7 lowercase letters, e.g. 'it'");
        } else {
            processFile(getLanguageFile(language));
        }
    }

    /**
     * Returns whether the given input is a plain language code. Anything else could point outside
     * of the messages folder, e.g. a path such as {@code ../secret}.
     *
     * @param input the user input to validate
     * @return true if the input is a valid language code
     */
    public static boolean isValidLanguageCode(String input) {
        return input != null && LANGUAGE_CODE_PATTERN.matcher(input).matches();
    }

    /**
     * Returns the help messages file for the given language code.
     *
     * @param language the language code, e.g. 'it'
     * @return the corresponding help messages file
     * @throws IllegalArgumentException if the language code is invalid
     */
    static File getLanguageFile(String language) {
        if (!isValidLanguageCode(language)) {
            throw new IllegalArgumentException("Invalid language code '" + language
                + "': expected 2 to 7 lowercase letters, e.g. 'it'");
        }
        return new File(FOLDER, "help_" + language + ".yml");
    }

    private void processFile(File file) {
        System.out.println("Checking '" + file.getName() + "'");
        HelpTranslationVerifier verifier = new HelpTranslationVerifier(file);

        // Check and output errors
        printIfNotEmpty("Missing sections", verifier.getMissingSections());
        printIfNotEmpty("Unknown sections", verifier.getUnknownSections());
        printIfNotEmpty("Missing command entries", verifier.getMissingCommands());
        printIfNotEmpty("Unknown command entries", verifier.getUnknownCommands());
    }

    private static void printIfNotEmpty(String label, List<String> values) {
        if (!values.isEmpty()) {
            System.out.println(label + ": " + String.join(", ", values));
        }
    }

    private static List<File> getHelpTranslations() {
        File[] files = listFilesOrThrow(new File(FOLDER));
        List<File> helpFiles = Arrays.stream(files)
            .filter(file -> HELP_MESSAGE_PATTERN.matcher(file.getName()).matches())
            .collect(Collectors.toList());
        if (helpFiles.isEmpty()) {
            throw new IllegalStateException("Could not get any matching files!");
        }
        return helpFiles;
    }
}
