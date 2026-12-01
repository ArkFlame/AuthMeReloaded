package fr.xephi.authme.data.captcha;

import fr.xephi.authme.data.ConcurrentTestSupport;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

/**
 * Test for {@link CaptchaCodeStorage}.
 */
class CaptchaCodeStorageTest {

    @Test
    void shouldGenerateOnlyOneCodeForConcurrentRequests() throws Exception {
        // given
        CaptchaCodeStorage storage = new CaptchaCodeStorage(30, 12);

        // when
        List<String> codes = ConcurrentTestSupport.runConcurrently(8, () -> storage.getCodeOrGenerateNew("Bobby"));

        // then
        String expected = codes.get(0);
        for (String code : codes) {
            assertThat(code, equalTo(expected));
        }
    }

    @Test
    void shouldNotReuseExpiredCode() {
        // given
        CaptchaCodeStorage storage = new CaptchaCodeStorage(30, 16);
        storage.setExpirationInMinutes(-1);

        // when
        String first = storage.getCodeOrGenerateNew("Bobby");
        String second = storage.getCodeOrGenerateNew("Bobby");

        // then
        assertThat(first.length(), equalTo(16));
        assertThat(second, not(equalTo(first)));
    }

    @Test
    void shouldRejectClearedCodeAndIssueFreshOne() {
        // given
        CaptchaCodeStorage storage = new CaptchaCodeStorage(30, 12);
        String code = storage.getCodeOrGenerateNew("Bobby");

        // when
        storage.clearCodeForNormalizedName("bobby");

        // then: the discarded code cannot be validated any more
        assertThat(storage.checkCodeForNormalizedName("bobby", code), equalTo(false));
        // and a fresh code is generated instead of restoring the old one
        String fresh = storage.getCodeOrGenerateNew("Bobby");
        assertThat(fresh, not(equalTo(code)));
        assertThat(storage.checkCodeForNormalizedName("bobby", fresh), equalTo(true));
    }
}
