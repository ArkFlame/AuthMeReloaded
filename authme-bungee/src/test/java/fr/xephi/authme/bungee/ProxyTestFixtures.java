package fr.xephi.authme.bungee;

import fr.xephi.authme.testing.ProxyMessageTestFixtures;

import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

/** BungeeCord-specific fixtures; platform-neutral helpers live in {@link ProxyMessageTestFixtures}. */
final class ProxyTestFixtures {
    private ProxyTestFixtures() {
    }

    static BungeeProxyConfiguration configuration() {
        return new BungeeProxyConfiguration(Set.of("lobby"), false, true,
            Set.of("/login", "/register", "/l", "/reg", "/email", "/captcha", "/2fa", "/totp", "/log"),
            true, true, "Authentication required.", true, false, "", "", "test-secret", false);
    }

    static byte[] message(String typeId, String playerName) {
        return ProxyMessageTestFixtures.message(typeId, playerName);
    }

    static byte[] chunkPayload(int seq, boolean last, String csv) {
        return ProxyMessageTestFixtures.chunkPayload(seq, last, csv);
    }

    static byte[] listPayload(String csv) {
        return ProxyMessageTestFixtures.listPayload(csv);
    }

    static void awaitFile(Path directory, String fileName, long timeoutSeconds) throws Exception {
        ProxyMessageTestFixtures.awaitFile(directory, fileName, timeoutSeconds);
    }

    static void assertPerformLoginPayload(byte[] payload, String expectedPlayerName, String sharedSecret) {
        ProxyMessageTestFixtures.assertPerformLoginPayload(payload, expectedPlayerName, sharedSecret);
    }

    static void assertPerformLoginPayload(byte[] payload, String expectedPlayerName, String sharedSecret,
                                          UUID expectedUuid) {
        ProxyMessageTestFixtures.assertPerformLoginPayload(payload, expectedPlayerName, sharedSecret, expectedUuid);
    }

    static void assertProxyStartedPayload(byte[] payload, String expectedPlatform) {
        ProxyMessageTestFixtures.assertProxyStartedPayload(payload, expectedPlatform);
    }

    static <T> T state(Object bridge, String fieldName) throws Exception {
        return ProxyMessageTestFixtures.state(bridge, fieldName);
    }

    static void setField(Object bridge, String fieldName, Object value) throws Exception {
        ProxyMessageTestFixtures.setField(bridge, fieldName, value);
    }
}
