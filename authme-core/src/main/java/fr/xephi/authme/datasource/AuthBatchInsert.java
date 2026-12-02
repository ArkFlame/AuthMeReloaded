package fr.xephi.authme.datasource;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.security.crypts.HashedPassword;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Batch INSERT builder shared by the Hikari and SQLite data sources; it never owns a connection. */
final class AuthBatchInsert {

    private AuthBatchInsert() {
    }

    /** Builds the INSERT for one row variant; {@code emailDefault} replaces the email value with DEFAULT. */
    static String buildSql(Columns col, String tableName, boolean withLocation, boolean emailDefault) {
        List<String> columns = new ArrayList<>(Arrays.asList(col.NAME, col.REAL_NAME, col.PASSWORD));
        if (!col.SALT.isEmpty()) { columns.add(col.SALT); }
        int emailIndex = columns.size();
        columns.add(col.EMAIL);
        columns.addAll(Arrays.asList(col.REGISTRATION_DATE, col.REGISTRATION_IP));
        if (!col.PLAYER_UUID.isEmpty()) { columns.add(col.PLAYER_UUID); }
        columns.addAll(Arrays.asList(col.LAST_IP, col.LAST_LOGIN));
        if (withLocation) {
            columns.addAll(Arrays.asList(col.LASTLOC_X, col.LASTLOC_Y, col.LASTLOC_Z));
            columns.addAll(Arrays.asList(col.LASTLOC_WORLD, col.LASTLOC_YAW, col.LASTLOC_PITCH));
        }
        if (!col.PREMIUM_UUID.isEmpty()) { columns.add(col.PREMIUM_UUID); }
        List<String> values = new ArrayList<>(Collections.nCopies(columns.size(), "?"));
        if (emailDefault) { values.set(emailIndex, "DEFAULT"); }
        return "INSERT INTO " + tableName + " (" + String.join(", ", columns) + ") VALUES ("
            + String.join(", ", values) + ");";
    }

    /** Binds one auth to a statement built by {@link #buildSql}; returns the next free parameter index. */
    static int bind(PreparedStatement pst, PlayerAuth auth, Columns col, boolean withLocation,
                    boolean emailDefault) throws SQLException {
        int index = 1;
        pst.setString(index++, auth.getNickname());
        pst.setString(index++, auth.getRealName());
        HashedPassword password = auth.getPassword();
        pst.setString(index++, password.getHash());
        if (!col.SALT.isEmpty()) { pst.setString(index++, password.getSalt()); }
        if (!emailDefault) { pst.setString(index++, auth.getEmail()); }
        pst.setLong(index++, auth.getRegistrationDate());
        pst.setString(index++, auth.getRegistrationIp());
        if (!col.PLAYER_UUID.isEmpty()) { pst.setString(index++, Objects.toString(auth.getUuid(), null)); }
        pst.setString(index++, auth.getLastIp());
        Long lastLogin = auth.getLastLogin();
        if (lastLogin == null) {
            pst.setNull(index++, Types.BIGINT);
        } else {
            pst.setLong(index++, lastLogin);
        }
        if (withLocation) {
            pst.setDouble(index++, auth.getQuitLocX());
            pst.setDouble(index++, auth.getQuitLocY());
            pst.setDouble(index++, auth.getQuitLocZ());
            pst.setString(index++, auth.getWorld());
            pst.setFloat(index++, auth.getYaw());
            pst.setFloat(index++, auth.getPitch());
        }
        if (!col.PREMIUM_UUID.isEmpty()) { pst.setString(index++, Objects.toString(auth.getPremiumUuid(), null)); }
        return index;
    }
}
