package fr.xephi.authme.datasource;

import ch.jalu.datasourcecolumns.data.DataSourceValue;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.initialization.Reloadable;
import fr.xephi.authme.security.crypts.HashedPassword;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Interface for manipulating {@link PlayerAuth} objects from a data source.
 */
public interface DataSource extends Reloadable {

    /**
     * Return whether there is a record for the given username.
     *
     * @param user The username to look up
     * @return True if there is a record, false otherwise
     */
    boolean isAuthAvailable(String user);

    /**
     * Returns whether there is a record for the given username without blocking on the backing store.
     * Cache-backed data sources answer from their cache and schedule an asynchronous load on a miss;
     * implementations without a cache fall back to {@link #isAuthAvailable(String)}.
     *
     * @param user The username to look up
     * @return True if there is a record, false otherwise
     */
    default boolean isAuthAvailableCached(String user) {
        return isAuthAvailable(user);
    }

    /**
     * Returns the hashed password of the player.
     * @param user the user whose password should be retrieved
     * @return the password hash, or null if there is no record for the user
     */
    HashedPassword getPassword(String user);

    /**
     * Retrieves the PlayerAuth associated with the username.
     * @param user the user to retrieve
     * @return the PlayerAuth for the given username, or null if there is no record
     */
    PlayerAuth getAuth(String user);

    /**
     * Save a new PlayerAuth object.
     *
     * @param auth The new PlayerAuth to persist
     * @return True upon success, false upon failure
     */
    boolean saveAuth(PlayerAuth auth);

    /**
     * Saves the full state of several new accounts, as converters need it: the account row plus its
     * session fields, quit location (when the auth has a world) and premium UUID (when set).
     * <p>
     * The default implementation is best-effort: it applies the same writes as calling
     * {@link #saveAuth}, {@link #updateSession}, {@link #updateQuitLoc} and {@link #updatePremiumUuid}
     * per account, so a failure may leave some accounts (or some of their fields) already persisted.
     * It returns {@code true} only when every step succeeded. SQL implementations override this with
     * one atomic transaction.
     *
     * @param auths the accounts to persist
     * @return true if every account was persisted, false otherwise
     */
    default boolean saveAuthBatch(Collection<PlayerAuth> auths) {
        boolean allSaved = true;
        for (PlayerAuth auth : auths) {
            // Only enrich a row that was just created, matching the per-row converter behavior: an
            // update on a failed insert would otherwise touch an account this batch did not create.
            boolean saved = saveAuth(auth);
            if (saved) {
                saved = updateSession(auth);
                if (auth.getWorld() != null) {
                    saved &= updateQuitLoc(auth);
                }
                if (auth.getPremiumUuid() != null) {
                    saved &= updatePremiumUuid(auth);
                }
            }
            allSaved &= saved;
        }
        return allSaved;
    }

    /**
     * Update the session of a record (IP, last login, real name).
     *
     * @param auth The PlayerAuth object to update in the database
     * @return True upon success, false upon failure
     */
    boolean updateSession(PlayerAuth auth);

    /**
     * Persists all state changed by a logout in one operation: IP, last login, real name,
     * quit location (when the auth has a world), logged-in flag and session flag. Implementations
     * with a batched SQL update should override this instead of borrowing a connection per column group.
     *
     * @param auth the player whose quit should be persisted
     * @return True upon success, false upon failure
     */
    default boolean updateOnQuit(PlayerAuth auth) {
        boolean updated = updateSession(auth);
        if (auth.getWorld() != null) {
            updated &= updateQuitLoc(auth);
        }
        setUnlogged(auth.getNickname());
        revokeSession(auth.getNickname());
        return updated;
    }

    /**
     * Update the password of the given PlayerAuth object.
     *
     * @param auth The PlayerAuth whose password should be updated
     * @return True upon success, false upon failure
     */
    boolean updatePassword(PlayerAuth auth);

    /**
     * Update the password of the given player.
     *
     * @param user The user whose password should be updated
     * @param password The new password
     * @return True upon success, false upon failure
     */
    boolean updatePassword(String user, HashedPassword password);

    /**
     * Get all records in the database whose last login was before the given time.
     *
     * @param until The minimum last login
     * @return The account names selected to purge
     */
    Set<String> getRecordsToPurge(long until);

    /**
     * Purge the given players from the database.
     *
     * @param toPurge The players to purge
     */
    void purgeRecords(Collection<String> toPurge);

    /**
     * Remove a user record from the database.
     *
     * @param user The user to remove
     * @return True upon success, false upon failure
     */
    boolean removeAuth(String user);

    /**
     * Update the quit location of a PlayerAuth.
     *
     * @param auth The entry whose quit location should be updated
     * @return True upon success, false upon failure
     */
    boolean updateQuitLoc(PlayerAuth auth);

    /**
     * Return all usernames associated with the given IP address.
     *
     * @param ip The IP address to look up
     * @return Usernames associated with the given IP address
     */
    List<String> getAllAuthsByIp(String ip);

    /**
     * Return the number of accounts associated with the given email address.
     *
     * @param email The email address to look up
     * @return Number of accounts using the given email address
     */
    int countAuthsByEmail(String email);

    /**
     * Update the email of the PlayerAuth in the data source.
     *
     * @param auth The PlayerAuth whose email should be updated
     * @return True upon success, false upon failure
     */
    boolean updateEmail(PlayerAuth auth);

    /**
     * Close the underlying connections to the data source.
     */
    void closeConnection();

    /**
     * Return the data source type.
     *
     * @return the data source type
     */
    DataSourceType getType();

    /**
     * Query the datasource whether the player is logged in or not.
     *
     * @param user The name of the player to verify
     * @return True if logged in, false otherwise
     */
    boolean isLogged(String user);

    /**
     * Set a player as logged in.
     *
     * @param user The name of the player to change
     */
    void setLogged(String user);

    /**
     * Set a player as unlogged (not logged in).
     *
     * @param user The name of the player to change
     */
    void setUnlogged(String user);

    /**
     * Query the datasource whether the player has an active session or not.
     * Warning: this value won't expire, you have also to check the user's last login timestamp.
     *
     * @param user The name of the player to verify
     * @return True if the user has a valid session, false otherwise
     */
    boolean hasSession(String user);

    /**
     * Mark the user's hasSession value to true.
     *
     * @param user The name of the player to change
     */
    void grantSession(String user);

    /**
     * Mark the user's hasSession value to false.
     *
     * @param user The name of the player to change
     */
    void revokeSession(String user);

    /**
     * Set all players who are marked as logged in as NOT logged in.
     */
    void purgeLogged();

    /**
     * Return all players which are logged in and whose email is not set.
     *
     * @return logged in players with no email
     */
    List<String> getLoggedPlayersWithEmptyMail();

    /**
     * Return the number of registered accounts.
     *
     * @return Total number of accounts
     */
    int getAccountsRegistered();

    /**
     * Update a player's real name (capitalization).
     *
     * @param user The name of the user (lowercase)
     * @param realName The real name of the user (proper casing)
     * @return True upon success, false upon failure
     */
    boolean updateRealName(String user, String realName);

    /**
     * Returns the email of the user.
     *
     * @param user the user to retrieve an email for
     * @return the email saved for the user, or null if user or email is not present
     */
    DataSourceValue<String> getEmail(String user);

    /**
     * Return all players of the database.
     *
     * @return List of all players
     */
    List<PlayerAuth> getAllAuths();

    /**
     * Returns the last ten players who have recently logged in (first ten players with highest last login date).
     *
     * @return the 10 last players who last logged in
     */
    List<PlayerAuth> getRecentlyLoggedInPlayers();

    /**
     * Sets the given TOTP key to the player's account.
     * @param user the name of the player to modify
     * @param totpKey the totp key to set, or null to remove the key
     * @return true upon success, false upon failure
     */
    boolean setTotpKey(String user, String totpKey);

    /**
     * Stores a TOTP key only if the account does not have one yet, in a single conditional write. Used when
     * a player confirms a new key: a stale confirmation must not replace a key that is already in place.
     *
     * @param user the name of the player to modify
     * @param totpKey the totp key to store
     * @return true if the key was stored, false if the account already had a key or the write failed
     */
    boolean enableTotpKey(String user, String totpKey);

    /**
     * Removes the TOTP key if present of the given player's account.
     *
     * @param user the name of the player to modify
     * @return True upon success, false upon failure
     */
    default boolean removeTotpKey(String user) {
        return setTotpKey(user, null);
    }

    /**
     * Updates the premium UUID of the given PlayerAuth object.
     * Set {@link PlayerAuth#getPremiumUuid()} to the Mojang UUID to enable premium mode,
     * or to null to disable it.
     *
     * @param auth the PlayerAuth whose premium UUID should be updated
     * @return True upon success, false upon failure
     */
    boolean updatePremiumUuid(PlayerAuth auth);

    /**
     * Returns a list of all lowercase player names that have premium mode enabled.
     *
     * @return list of premium player names (lowercase)
     */
    List<String> getPremiumUsernames();

    /**
     * Reload the data source.
     */
    @Override
    void reload();

    /**
     * Invalidate any cached data related to the specified player name.
     *
     * @param playerName the player name
     */
    default void invalidateCache(String playerName) {
    }
}
