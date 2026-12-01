package fr.xephi.authme.util;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Utility class about the InternetProtocol
 */
public final class InternetProtocolUtils {

    // These are checked on login/join paths; avoid an InetAddress lookup for the common literals
    private static final String LOCALHOST = "localhost";
    private static final String IPV4_LOOPBACK = "127.0.0.1";
    private static final String IPV6_LOOPBACK = "::1";
    private static final String BRACKETED_IPV6_LOOPBACK = "[::1]";

    // Utility class
    private InternetProtocolUtils() {
    }

    /**
     * Checks if the specified address is a loopback address. This can be one of the following:
     * <ul>
     * <li>127.0.0.1</li>
     * <li>localhost</li>
     * <li>[::1]</li>
     * </ul>
     *
     * @param address address to check
     * @return true if the address is a loopback one
     */
    public static boolean isLoopbackAddress(String address) {
        // InetAddress.getByName(null) and getByName("") both return loopback, which would
        // wrongly exempt a player with a missing address from the per-IP account limit.
        if (StringUtils.isBlank(address)) {
            return false;
        }
        if (LOCALHOST.equals(address) || IPV4_LOOPBACK.equals(address)
                || IPV6_LOOPBACK.equals(address) || BRACKETED_IPV6_LOOPBACK.equals(address)) {
            return true;
        }
        try {
            return InetAddress.getByName(address).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
