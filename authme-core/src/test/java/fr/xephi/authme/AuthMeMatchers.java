package fr.xephi.authme;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.security.crypts.HashedPassword;
import org.hamcrest.Description;
import org.hamcrest.Matcher;
import org.hamcrest.TypeSafeMatcher;

import java.util.Objects;

/**
 * Custom matchers for AuthMe entities. All matchers are null-safe for the matched value:
 * a null value simply does not match.
 */
public final class AuthMeMatchers {

    private AuthMeMatchers() {
    }

    /**
     * Matches a hash with the given value and no salt.
     *
     * @param hash the expected hash
     * @return the matcher
     */
    public static Matcher<? super HashedPassword> equalToHash(String hash) {
        return equalToHash(new HashedPassword(hash));
    }

    /**
     * Matches a hash with the given value and salt.
     *
     * @param hash the expected hash
     * @param salt the expected salt
     * @return the matcher
     */
    public static Matcher<? super HashedPassword> equalToHash(String hash, String salt) {
        return equalToHash(new HashedPassword(hash, salt));
    }

    /**
     * Matches all fields of a {@link HashedPassword}.
     *
     * @param hash the expected hash
     * @return the matcher
     */
    public static Matcher<? super HashedPassword> equalToHash(HashedPassword hash) {
        Objects.requireNonNull(hash, "hash");
        return new TypeSafeMatcher<HashedPassword>() {
            @Override
            public boolean matchesSafely(HashedPassword item) {
                return Objects.equals(hash.getHash(), item.getHash())
                    && Objects.equals(hash.getSalt(), item.getSalt());
            }

            @Override
            public void describeTo(Description description) {
                StringBuilder representation = new StringBuilder("'").append(hash.getHash()).append("'");
                if (hash.getSalt() != null) {
                    representation.append(", '").append(hash.getSalt()).append("'");
                }
                description.appendValue("HashedPassword(" + representation + ")");
            }
        };
    }

    /**
     * Matches the nickname, real name, email and last IP of a {@link PlayerAuth}.
     *
     * @param name the expected nickname
     * @param realName the expected real name
     * @param email the expected email
     * @param lastIp the expected last IP
     * @return the matcher
     */
    public static Matcher<? super PlayerAuth> hasAuthBasicData(String name, String realName,
                                                               String email, String lastIp) {
        return new TypeSafeMatcher<PlayerAuth>() {
            @Override
            public boolean matchesSafely(PlayerAuth item) {
                return Objects.equals(name, item.getNickname())
                    && Objects.equals(realName, item.getRealName())
                    && Objects.equals(email, item.getEmail())
                    && Objects.equals(lastIp, item.getLastIp());
            }

            @Override
            public void describeTo(Description description) {
                description.appendValue(String.format("PlayerAuth with name %s, realname %s, email %s, lastIp %s",
                    name, realName, email, lastIp));
            }

            @Override
            public void describeMismatchSafely(PlayerAuth item, Description description) {
                description.appendValue(String.format("PlayerAuth with name %s, realname %s, email %s, lastIp %s",
                    item.getNickname(), item.getRealName(), item.getEmail(), item.getLastIp()));
            }
        };
    }

    /**
     * Matches the registration IP and date of a {@link PlayerAuth}.
     *
     * @param registrationIp the expected registration IP
     * @param registrationDate the expected registration date
     * @return the matcher
     */
    public static Matcher<? super PlayerAuth> hasRegistrationInfo(String registrationIp, long registrationDate) {
        return new TypeSafeMatcher<PlayerAuth>() {
            @Override
            public boolean matchesSafely(PlayerAuth item) {
                return Objects.equals(registrationIp, item.getRegistrationIp())
                    && registrationDate == item.getRegistrationDate();
            }

            @Override
            public void describeTo(Description description) {
                description.appendValue(String.format("PlayerAuth with reg. IP %s and reg date %d",
                    registrationIp, registrationDate));
            }

            @Override
            public void describeMismatchSafely(PlayerAuth item, Description description) {
                description.appendValue(String.format("PlayerAuth with reg. IP %s and reg date %d",
                    item.getRegistrationIp(), item.getRegistrationDate()));
            }
        };
    }

    /**
     * Matches the quit location of the given {@link PlayerAuth}.
     *
     * @param auth the player auth holding the expected location
     * @return the matcher
     */
    public static Matcher<? super PlayerAuth> hasAuthLocation(PlayerAuth auth) {
        Objects.requireNonNull(auth, "auth");
        return hasAuthLocation(auth.getQuitLocX(), auth.getQuitLocY(), auth.getQuitLocZ(), auth.getWorld(),
            auth.getYaw(), auth.getPitch());
    }

    /**
     * Matches the quit location of a {@link PlayerAuth}.
     *
     * @param x the expected x coordinate
     * @param y the expected y coordinate
     * @param z the expected z coordinate
     * @param world the expected world
     * @param yaw the expected yaw
     * @param pitch the expected pitch
     * @return the matcher
     */
    public static Matcher<? super PlayerAuth> hasAuthLocation(double x, double y, double z,
                                                              String world, float yaw, float pitch) {
        return new TypeSafeMatcher<PlayerAuth>() {
            @Override
            public boolean matchesSafely(PlayerAuth item) {
                return x == item.getQuitLocX()
                    && y == item.getQuitLocY()
                    && z == item.getQuitLocZ()
                    && Objects.equals(world, item.getWorld())
                    && yaw == item.getYaw()
                    && pitch == item.getPitch();
            }

            @Override
            public void describeTo(Description description) {
                description.appendValue(
                    String.format("PlayerAuth with quit location (x: %f, y: %f, z: %f, world: %s, yaw: %f, pitch: %f)",
                        x, y, z, world, yaw, pitch));
            }
        };
    }

    /**
     * Matches a string of the given length.
     *
     * @param length the expected length
     * @return the matcher
     */
    public static Matcher<String> stringWithLength(int length) {
        return new TypeSafeMatcher<String>() {
            @Override
            protected boolean matchesSafely(String item) {
                return item != null && item.length() == length;
            }

            @Override
            public void describeTo(Description description) {
                description.appendText("String with length " + length);
            }
        };
    }

}
