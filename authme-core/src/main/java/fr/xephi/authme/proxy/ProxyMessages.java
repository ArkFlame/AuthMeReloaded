package fr.xephi.authme.proxy;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;

import java.util.UUID;

/**
 * Serializes and parses plugin messages exchanged between a proxy bridge and backend AuthMe servers.
 * Shared by the Bungee and Velocity bridges so the binary wire format stays identical.
 */
public final class ProxyMessages {

    private ProxyMessages() {
    }

    /** Builds the binary {@code perform.login} payload sent to a backend server. */
    public static byte[] performLogin(String typeId, String playerName, long timestamp,
                                      UUID verifiedPremiumUuid, String hmac) {
        requireNonBlank(typeId, "message type");
        requireNonBlank(playerName, "player name");
        requireNonBlank(hmac, "HMAC");
        ByteArrayDataOutput output = ByteStreams.newDataOutput();
        output.writeUTF(typeId);
        output.writeUTF(playerName);
        output.writeLong(timestamp);
        output.writeUTF(verifiedPremiumUuid == null ? "" : verifiedPremiumUuid.toString());
        output.writeUTF(hmac);
        return output.toByteArray();
    }

    /** Builds the binary {@code proxy.started} handshake payload sent to a backend server. */
    public static byte[] proxyStarted(String proxyIdentity) {
        requireNonBlank(proxyIdentity, "proxy identity");
        ByteArrayDataOutput output = ByteStreams.newDataOutput();
        output.writeUTF(ProxyMessageType.PROXY_STARTED.id());
        output.writeUTF(proxyIdentity);
        return output.toByteArray();
    }

    /**
     * Parses a canonical {@code perform.login} payload. A blank name or HMAC is rejected instead of
     * being handed to a caller as a login without a signature.
     *
     * @param payload the binary plugin-message payload
     * @return the decoded fields
     * @throws IllegalArgumentException if the payload is malformed or a required field is blank
     */
    public static PerformLogin parsePerformLogin(byte[] payload) {
        ByteArrayDataInput input = ByteStreams.newDataInput(payload);
        try {
            String typeId = input.readUTF();
            if (!ProxyMessageType.PERFORM_LOGIN.id().equals(typeId)) {
                throw new IllegalArgumentException("Unexpected message type: " + typeId);
            }
            String playerName = input.readUTF();
            long timestamp = input.readLong();
            String uuid = input.readUTF();
            String hmac = input.readUTF();
            requireNonBlank(playerName, "player name");
            requireNonBlank(hmac, "HMAC");
            UUID verifiedPremiumUuid;
            try {
                verifiedPremiumUuid = uuid.isEmpty() ? null : UUID.fromString(uuid);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(
                    "Malformed perform.login payload: invalid premium UUID '" + uuid + "'", e);
            }
            return new PerformLogin(playerName, timestamp, verifiedPremiumUuid, hmac);
        } catch (IllegalStateException | IndexOutOfBoundsException e) {
            throw new IllegalArgumentException("Malformed perform.login payload", e);
        }
    }

    private static void requireNonBlank(String value, String field) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing " + field + " in proxy message");
        }
    }

    /** Decoded fields of a canonical {@code perform.login} payload. */
    public static final class PerformLogin {
        private final String playerName;
        private final long timestamp;
        private final UUID verifiedPremiumUuid;
        private final String hmac;

        private PerformLogin(String playerName, long timestamp, UUID verifiedPremiumUuid, String hmac) {
            this.playerName = playerName;
            this.timestamp = timestamp;
            this.verifiedPremiumUuid = verifiedPremiumUuid;
            this.hmac = hmac;
        }

        public String playerName() {
            return playerName;
        }

        public long timestamp() {
            return timestamp;
        }

        public UUID verifiedPremiumUuid() {
            return verifiedPremiumUuid;
        }

        public String hmac() {
            return hmac;
        }
    }
}
