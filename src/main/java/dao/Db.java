package dao;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Connections to the MySQL database. The address, user and password are not written in the code: they are
 * read, in this order, from
 * <ol>
 *   <li>the Java properties rdv.db.url, rdv.db.user, rdv.db.password (the JUnit tests point rdv.db.url to the
 *       separate test database rdv_usto_test, so they never touch the real data);</li>
 *   <li>the environment variables RDV_DB_URL, RDV_DB_USER, RDV_DB_PASSWORD (handy on another computer);</li>
 *   <li>the file {@code db.properties} in the folder the application is started from (the project folder
 *       in NetBeans), or else {@code ~/.rdv-usto/db.properties} (keys url, user, password).</li>
 * </ol>
 * Keep db.properties out of any archive or repository you share: it holds the password.
 */
public final class Db {
    private static final String DEFAULT_URL =
        "jdbc:mysql://localhost:3306/rdv_usto?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Africa/Algiers&characterEncoding=UTF-8";

    private static final String URL, USER, PASS;
    private static final Properties FILE;                    // the other settings of db.properties (phone.url...)

    static {
        Properties file = load();
        FILE = file;
        URL = pick("RDV_DB_URL", file.getProperty("url"), DEFAULT_URL);
        USER = pick("RDV_DB_USER", file.getProperty("user"), "root");
        PASS = pick("RDV_DB_PASSWORD", file.getProperty("password"), null);
    }

    private Db() {}

    public static Connection get() throws SQLException {
        if (PASS == null) throw new SQLException("No database password: create db.properties (see db.properties.example) "
                + "in the folder the application starts from, or in ~/.rdv-usto/, or set RDV_DB_PASSWORD.");
        return DriverManager.getConnection(URL, USER, PASS);
    }

    /**
     * Another setting of db.properties, or of the environment (key "phone.url" → variable RDV_PHONE_URL);
     * null when it is not set. Never use it for the password.
     */
    public static String setting(String key) {
        String e = System.getenv("RDV_" + key.toUpperCase(java.util.Locale.ROOT).replace('.', '_'));
        if (e != null && !e.isBlank()) return e.strip();
        String f = FILE.getProperty(key);
        return f == null || f.isBlank() ? null : f.strip();
    }

    /** True when a password was found (environment, Java property or db.properties). */
    public static boolean configured() { return PASS != null; }

    /** Where the settings were read from (never the password itself), for the start-up log. */
    public static String source() {
        if (System.getenv("RDV_DB_PASSWORD") != null) return "environment variables";
        Path f = settingsFile();
        return f != null ? f.toAbsolutePath().toString() : "built-in defaults";
    }

    private static String pick(String env, String fromFile, String fallback) {
        // a Java property wins (-Drdv.db.url=…): the JUnit tests use it to work on their own test database
        String prop = System.getProperty(env.toLowerCase(java.util.Locale.ROOT).replace("rdv_db_", "rdv.db."));
        if (prop != null && !prop.isBlank()) return prop;
        String e = System.getenv(env);
        if (e != null && !e.isBlank()) return e;
        if (fromFile != null && !fromFile.isBlank()) return fromFile.strip();
        return fallback;
    }

    private static Path settingsFile() {
        for (Path p : new Path[]{Path.of("db.properties"), Path.of(System.getProperty("user.home"), ".rdv-usto", "db.properties")}) {
            if (Files.isRegularFile(p)) return p;
        }
        return null;
    }

    private static Properties load() {
        Properties props = new Properties();
        Path f = settingsFile();
        if (f == null) return props;
        try (InputStream in = Files.newInputStream(f)) {
            props.load(in);
        } catch (IOException ex) {
            System.err.println("Database settings not read from " + f + ": " + ex.getMessage());
        }
        return props;
    }
}
