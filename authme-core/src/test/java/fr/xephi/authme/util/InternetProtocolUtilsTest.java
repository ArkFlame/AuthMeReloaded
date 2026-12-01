package fr.xephi.authme.util;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link InternetProtocolUtils}
 */
class InternetProtocolUtilsTest {

    @Test
    void shouldRecognizeLoopbackAddresses() {
        // loopback
        assertThat(InternetProtocolUtils.isLoopbackAddress("localhost"), equalTo(true));
        assertThat(InternetProtocolUtils.isLoopbackAddress("127.0.0.1"), equalTo(true));
        assertThat(InternetProtocolUtils.isLoopbackAddress("::1"), equalTo(true));
        assertThat(InternetProtocolUtils.isLoopbackAddress("[::1]"), equalTo(true));
        // non-literal loopback forms still go through InetAddress
        assertThat(InternetProtocolUtils.isLoopbackAddress("127.0.0.2"), equalTo(true));
    }

    @Test
    void shouldRejectNonLoopbackAddresses() {
        assertThat(InternetProtocolUtils.isLoopbackAddress("192.168.1.1"), equalTo(false));
    }

    @Test
    void shouldRejectMissingAddresses() {
        // InetAddress.getByName(null) and getByName("") resolve to loopback, but a
        // player with no address must not be exempted from the per-IP account limit.
        assertThat(InternetProtocolUtils.isLoopbackAddress(null), equalTo(false));
        assertThat(InternetProtocolUtils.isLoopbackAddress(""), equalTo(false));
        assertThat(InternetProtocolUtils.isLoopbackAddress("  "), equalTo(false));
    }
}
