package tools.helptranslation;

import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link VerifyHelpTranslations}.
 */
class VerifyHelpTranslationsTest {

    @Test
    void acceptsPlainLanguageCodes() {
        assertTrue(VerifyHelpTranslations.isValidLanguageCode("en"));
        assertTrue(VerifyHelpTranslations.isValidLanguageCode("it"));
        assertTrue(VerifyHelpTranslations.isValidLanguageCode("zhcn"));
    }

    @Test
    void rejectsPathTraversalAndOtherInput() {
        assertFalse(VerifyHelpTranslations.isValidLanguageCode("../x"));
        assertFalse(VerifyHelpTranslations.isValidLanguageCode(".."));
        assertFalse(VerifyHelpTranslations.isValidLanguageCode("en.yml"));
        assertFalse(VerifyHelpTranslations.isValidLanguageCode("EN"));
        assertFalse(VerifyHelpTranslations.isValidLanguageCode("abcdefgh"));
        assertFalse(VerifyHelpTranslations.isValidLanguageCode(""));
        assertFalse(VerifyHelpTranslations.isValidLanguageCode(null));
    }

    @Test
    void resolvesValidLanguageToHelpFile() {
        File file = VerifyHelpTranslations.getLanguageFile("it");

        assertEquals("help_it.yml", file.getName());
    }

    @Test
    void traversalInputIsRejectedWithClearError() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
            () -> VerifyHelpTranslations.getLanguageFile("../x"));

        assertTrue(exception.getMessage().contains("Invalid language code"));
    }
}
