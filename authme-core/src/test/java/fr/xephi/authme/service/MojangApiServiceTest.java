package fr.xephi.authme.service;

import fr.xephi.authme.TestHelper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link MojangApiService}: malformed names must be rejected without contacting Mojang.
 */
class MojangApiServiceTest {

    private final MojangApiService service = new MojangApiService();

    @BeforeAll
    static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t", "\n"})
    void shouldRejectBlankNameForProfileLookup(String username) {
        assertThat(service.fetchUuidByName(username), equalTo(Optional.empty()));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void shouldRejectBlankNameForSessionLookup(String username) {
        assertThat(service.hasJoined(username, "serverHash"), equalTo(Optional.empty()));
    }

    @Test
    void shouldRejectBlankServerHash() {
        assertThat(service.hasJoined("Notch", null), equalTo(Optional.empty()));
        assertThat(service.hasJoined("Notch", ""), equalTo(Optional.empty()));
    }
}
