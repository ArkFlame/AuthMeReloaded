package fr.xephi.authme.proxy;

import org.junit.jupiter.api.Test;

import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Contract tests for chunked premium-list parsing and malformed/empty payload handling. */
class PremiumNamesTest {

    @Test
    void shouldReplaceNamesFromSingleChunk() {
        PremiumNames names = new PremiumNamesFixture().newNames();

        names.handleChunk("0:1:Notch,Jeb_");

        assertTrue(names.contains("notch"));
        assertTrue(names.contains("jeb_"));
    }

    @Test
    void shouldBufferChunksUntilLastAndDiscardOutOfOrderOnes() {
        PremiumNamesFixture fixture = new PremiumNamesFixture();
        PremiumNames names = fixture.newNames();

        names.handleChunk("broken");
        assertTrue(fixture.warnings().size() >= 1, "malformed payload must be reported");
        assertFalse(names.contains("notch"));

        names.handleChunk("0:0:Notch");
        assertFalse(names.contains("notch"), "non-final chunk must not be applied yet");

        names.handleChunk("1:1:Jeb_");
        assertTrue(names.contains("notch"));
        assertTrue(names.contains("jeb_"));

        names.handleChunk("2:1:Herobrine");
        assertFalse(names.contains("herobrine"));
    }

    @Test
    void shouldIgnoreNamesThatNormalizeToEmpty() {
        Function<String, String> droppingNormalizer = name -> "x".equals(name) ? "" : name;
        PremiumNames names = new PremiumNamesFixture().newNames(droppingNormalizer);

        names.handleChunk("0:1:x,y");

        assertFalse(names.contains(""));
        assertTrue(names.contains("y"));
    }
}
