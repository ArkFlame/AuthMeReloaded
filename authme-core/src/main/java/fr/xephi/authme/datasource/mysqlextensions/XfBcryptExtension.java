package fr.xephi.authme.datasource.mysqlextensions;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.Columns;
import fr.xephi.authme.security.crypts.HashedPassword;
import fr.xephi.authme.security.crypts.XfBCrypt;
import fr.xephi.authme.settings.Settings;
import fr.xephi.authme.settings.properties.HooksSettings;

import java.nio.charset.StandardCharsets;
import java.sql.Blob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Extension for XFBCRYPT.
 */
class XfBcryptExtension extends MySqlExtension {

    /** Keeps the IN clause below the parameter limit of MySQL, MariaDB and PostgreSQL. */
    private static final int ID_BATCH_SIZE = 500;

    private final String xfPrefix;
    private final int xfGroup;

    XfBcryptExtension(Settings settings, Columns col) {
        super(settings, col);
        this.xfPrefix = settings.getProperty(HooksSettings.XF_TABLE_PREFIX);
        this.xfGroup = settings.getProperty(HooksSettings.XF_ACTIVATED_GROUP_ID);
    }

    @Override
    public void saveAuth(PlayerAuth auth, Connection con) throws SQLException {
        OptionalInt authId = retrieveIdFromTable(auth.getNickname(), con);
        if (authId.isPresent()) {
            updateXenforoTablesOnSave(auth, authId.getAsInt(), con);
        }
    }

    private void updateXenforoTablesOnSave(PlayerAuth auth, int id, Connection con) throws SQLException {
        // Insert player password, salt in xf_user_authenticate
        String sql = "INSERT INTO " + xfPrefix + "user_authenticate (user_id, scheme_class, data) VALUES (?,?,?)";
        try (PreparedStatement pst = con.prepareStatement(sql)) {
            pst.setInt(1, id);
            pst.setString(2, XfBCrypt.SCHEME_CLASS);
            pst.setBlob(3, createHashBlob(auth.getPassword().getHash(), con));
            pst.executeUpdate();
        }
        // Update player group and permission combination in xf_users
        setIntColumns(tableName, tableName,
            new String[]{"user_group_id", "permission_combination_id"}, xfGroup, auth.getNickname(), con);
        // Insert player privacy combination in xf_user_privacy
        sql = "INSERT INTO " + xfPrefix + "user_privacy (user_id, allow_view_profile, allow_post_profile, "
            + "allow_send_personal_conversation, allow_view_identities, allow_receive_news_feed) VALUES (?,?,?,?,?,?)";
        try (PreparedStatement pst = con.prepareStatement(sql)) {
            pst.setInt(1, id);
            pst.setString(2, "everyone");
            pst.setString(3, "members");
            pst.setString(4, "members");
            pst.setString(5, "everyone");
            pst.setString(6, "everyone");
            pst.executeUpdate();
        }
        // Insert player group relation in xf_user_group_relation
        sql = "INSERT INTO " + xfPrefix + "user_group_relation (user_id, user_group_id, is_primary) VALUES (?,?,?)";
        try (PreparedStatement pst = con.prepareStatement(sql)) {
            pst.setInt(1, id);
            pst.setInt(2, xfGroup);
            pst.setString(3, "1");
            pst.executeUpdate();
        }
    }

    @Override
    public void extendAuth(PlayerAuth auth, int id, Connection con) throws SQLException {
        try (PreparedStatement pst = con.prepareStatement(
            "SELECT data FROM " + xfPrefix + "user_authenticate WHERE user_id=?;")) {
            pst.setInt(1, id);
            try (ResultSet rs = pst.executeQuery()) {
                if (rs.next()) {
                    applyData(auth, rs);
                }
            }
        }
    }

    @Override
    public void extendAuths(Map<Integer, PlayerAuth> authsById, Connection con) throws SQLException {
        if (authsById.isEmpty()) {
            return;
        }
        List<Integer> ids = new ArrayList<>(authsById.keySet());
        for (int from = 0; from < ids.size(); from += ID_BATCH_SIZE) {
            List<Integer> batch = ids.subList(from, Math.min(from + ID_BATCH_SIZE, ids.size()));
            String placeholders = String.join(",", Collections.nCopies(batch.size(), "?"));
            String sql = "SELECT user_id, data FROM " + xfPrefix + "user_authenticate WHERE user_id IN ("
                + placeholders + ");";
            try (PreparedStatement pst = con.prepareStatement(sql)) {
                for (int i = 0; i < batch.size(); i++) {
                    pst.setInt(i + 1, batch.get(i));
                }
                try (ResultSet rs = pst.executeQuery()) {
                    while (rs.next()) {
                        PlayerAuth auth = authsById.get(rs.getInt("user_id"));
                        if (auth != null) {
                            applyData(auth, rs);
                        }
                    }
                }
            }
        }
    }

    private static void applyData(PlayerAuth auth, ResultSet rs) throws SQLException {
        Blob blob = rs.getBlob("data");
        byte[] bytes = blob.getBytes(1, (int) blob.length());
        auth.setPassword(new HashedPassword(XfBCrypt.getHashFromBlob(bytes)));
    }

    @Override
    public void changePassword(String user, HashedPassword password, Connection con) throws SQLException {
        OptionalInt authId = retrieveIdFromTable(user, con);
        if (authId.isPresent()) {
            final int id = authId.getAsInt();
            // Update both columns of the same row in one statement instead of one query per column
            String sql = "UPDATE " + xfPrefix + "user_authenticate SET data=?, scheme_class=? WHERE user_id=?;";
            try (PreparedStatement pst = con.prepareStatement(sql)) {
                pst.setBlob(1, createHashBlob(password.getHash(), con));
                pst.setString(2, XfBCrypt.SCHEME_CLASS);
                pst.setInt(3, id);
                pst.executeUpdate();
            }
        }
    }

    @Override
    public void removeAuth(String user, Connection con) throws SQLException {
        OptionalInt authId = retrieveIdFromTable(user, con);
        if (authId.isPresent()) {
            String sql = "DELETE FROM " + xfPrefix + "user_authenticate WHERE user_id=?;";
            try (PreparedStatement xfDelete = con.prepareStatement(sql)) {
                xfDelete.setInt(1, authId.getAsInt());
                xfDelete.executeUpdate();
            }
        }
    }

    private Blob createHashBlob(String hash, Connection con) throws SQLException {
        byte[] bytes = XfBCrypt.serializeHash(hash).getBytes(StandardCharsets.UTF_8);
        Blob blob = con.createBlob();
        blob.setBytes(1, bytes);
        return blob;
    }
}
