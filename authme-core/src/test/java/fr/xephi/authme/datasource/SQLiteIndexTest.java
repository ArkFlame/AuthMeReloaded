package fr.xephi.authme.datasource;

import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.settings.Settings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static fr.xephi.authme.datasource.SqlDataSourceTestUtil.mockSettings;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

/**
 * Checks the SQLite indexes backing the email lookup and the purge predicate. Both queries run
 * repeatedly, so a collation mismatch or a missing index turns them into full table scans.
 */
class SQLiteIndexTest {

    private Settings settings;
    private Columns col;
    private Connection connection;

    @BeforeEach
    void setUp() throws SQLException {
        TestHelper.setupLogger();
        settings = mockSettings();
        col = new Columns(settings);
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    @Test
    void shouldCreateNoCaseIndexForEmailOnFreshSchema() throws SQLException {
        createDataSource().setup();

        assertThat(indexNamesFor(col.EMAIL), contains("idx_authme_" + col.EMAIL + "_nocase"));
        assertThat(indexCollation("idx_authme_" + col.EMAIL + "_nocase", col.EMAIL), equalTo("NOCASE"));
    }

    @Test
    void shouldReplaceLegacyBinaryEmailIndex() throws SQLException {
        SQLite sqLite = createDataSource();
        sqLite.setup();
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("CREATE INDEX idx_authme_" + col.EMAIL + " ON authme (" + col.EMAIL + ")");
        }

        sqLite.setup();

        assertThat(indexNamesFor(col.EMAIL), contains("idx_authme_" + col.EMAIL + "_nocase"));
    }

    @Test
    void shouldUseNoCaseIndexForEmailLookup() throws SQLException {
        createDataSource().setup();

        String plan = explain("SELECT COUNT(*) FROM authme WHERE " + col.EMAIL + " = 'x' COLLATE NOCASE");
        assertThat(plan, containsString("idx_authme_" + col.EMAIL + "_nocase"));
        assertThat(plan, containsString("SEARCH"));
    }

    @Test
    void shouldIndexRegistrationDateForPurgeQuery() throws SQLException {
        createDataSource().setup();

        assertThat(indexNamesFor(col.REGISTRATION_DATE),
            hasItem("idx_authme_" + col.REGISTRATION_DATE));
        String plan = explain("SELECT " + col.NAME + " FROM authme WHERE " + col.REGISTRATION_DATE + " < 1");
        assertThat(plan, containsString("idx_authme_" + col.REGISTRATION_DATE.toLowerCase(Locale.ROOT)));
    }

    @Test
    void shouldReportBlankEmailAsEmpty() throws SQLException {
        SQLite sqLite = createDataSource();
        sqLite.setup();
        sqLite.saveAuth(PlayerAuth.builder().name("blankmail").realName("blankmail").email("").build());
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("UPDATE authme SET " + col.IS_LOGGED + " = 1");
        }

        assertThat(sqLite.getLoggedPlayersWithEmptyMail(), hasItem("blankmail"));
    }

    private SQLite createDataSource() {
        return new SQLite(settings, null, connection);
    }

    private List<String> indexNamesFor(String column) throws SQLException {
        List<String> names = new ArrayList<>();
        for (String index : indexNames()) {
            Map<String, String> collations = indexCollations(index);
            if (collations.containsKey(column.toLowerCase(Locale.ROOT))) {
                names.add(index);
            }
        }
        return names;
    }

    private List<String> indexNames() throws SQLException {
        List<String> names = new ArrayList<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA index_list(authme)")) {
            while (rs.next()) {
                names.add(rs.getString("name"));
            }
        }
        return names;
    }

    private Map<String, String> indexCollations(String index) throws SQLException {
        Map<String, String> collations = new HashMap<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA index_xinfo(" + index + ")")) {
            while (rs.next()) {
                String column = rs.getString("name");
                if (column != null) {
                    collations.put(column.toLowerCase(Locale.ROOT), rs.getString("coll"));
                }
            }
        }
        return collations;
    }

    private String indexCollation(String index, String column) throws SQLException {
        return indexCollations(index).get(column.toLowerCase(Locale.ROOT));
    }

    private String explain(String query) throws SQLException {
        StringBuilder plan = new StringBuilder();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("EXPLAIN QUERY PLAN " + query)) {
            while (rs.next()) {
                plan.append(rs.getString("detail")).append('\n');
            }
        }
        return plan.toString();
    }
}
