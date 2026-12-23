package testsupport;

import dao.Db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * The tests' own database, rdv_usto_test: the same tables as the real database rdv_usto, but empty, so a
 * test can create and delete what it wants without touching real accounts or appointments. It is rebuilt
 * once at the start of every test run (Maven passes its address in rdv.db.url, see pom.xml).
 */
public final class TestDatabase {
    private TestDatabase() {}

    private static final String REAL = "rdv_usto", TEST = "rdv_usto_test";
    private static boolean ready;

    /** Creates the empty test tables (once per run). Refuses to run on anything but the test database. */
    public static synchronized void prepare() throws SQLException {
        if (ready) return;
        String url = System.getProperty("rdv.db.url", "");
        if (!url.contains("/" + TEST)) throw new IllegalStateException("Tests must run on " + TEST + " (run them with Maven or NetBeans Test).");
        try (Connection c = Db.get(); Statement st = c.createStatement()) {
            List<String> tables = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_TYPE = 'BASE TABLE'")) {
                ps.setString(1, REAL);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) tables.add(rs.getString(1));
                }
            }
            st.execute("SET FOREIGN_KEY_CHECKS = 0");
            for (String t : tables) {
                st.execute("DROP TABLE IF EXISTS `" + TEST + "`.`" + t + "`");
                st.execute("CREATE TABLE `" + TEST + "`.`" + t + "` LIKE `" + REAL + "`.`" + t + "`");   // structure only, no rows
            }
            st.execute("SET FOREIGN_KEY_CHECKS = 1");
            pushTables(c, st);
        }
        ready = true;
    }

    /**
     * database/push.sql, in the test database only, when the real database does not have it yet: the
     * phone reminder tests can run before the script is run on rdv_usto.
     */
    private static void pushTables(Connection c, Statement st) throws SQLException {
        boolean column;
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM information_schema.COLUMNS "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = 'appointments' AND COLUMN_NAME = 'reminder_2h_sent'")) {
            ps.setString(1, TEST);
            try (ResultSet rs = ps.executeQuery()) { column = rs.next(); }
        }
        if (!column) st.execute("ALTER TABLE `" + TEST + "`.appointments ADD COLUMN reminder_2h_sent BOOLEAN NOT NULL DEFAULT FALSE");
        st.execute("CREATE TABLE IF NOT EXISTS `" + TEST + "`.push_subscriptions (id INT AUTO_INCREMENT PRIMARY KEY, "
                + "user_id INT NOT NULL, endpoint VARCHAR(600) NOT NULL, p256dh VARCHAR(200) NOT NULL, auth VARCHAR(60) NOT NULL, "
                + "created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE KEY uq_push_endpoint (endpoint), "
                + "FOREIGN KEY (user_id) REFERENCES `" + TEST + "`.users(id) ON DELETE CASCADE) DEFAULT CHARSET=utf8mb4");
    }

    /** Runs one SQL statement with parameters, returns the new id (or the rows changed). */
    public static int exec(String sql, Object... params) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            int n = ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getInt(1) : n;
            }
        }
    }

    /** A new student account (no password: it never signs in). */
    public static int student(String name) throws SQLException {
        return exec("INSERT INTO users (full_name, email, password_hash, role, active) VALUES (?, ?, '!test', 'STUDENT', 1)",
                name, name.toLowerCase().replace(' ', '.') + "." + System.nanoTime() + "@test.local");
    }

    /** A new service with 30-minute appointments and default rules. */
    public static int service(String name) throws SQLException {
        return exec("INSERT INTO services (name, duration_min, location, active) VALUES (?, 30, 'Bloc test', 1)",
                name + " " + System.nanoTime());
    }
}
