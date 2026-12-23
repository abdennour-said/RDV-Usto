package dao;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * Copies the whole database (tables and rows) from this computer to an online MySQL database (Aiven), so the
 * phone version on the internet and the desktop app can share the same data.
 *
 * <p>The local database (db.properties) is only read, never changed. The online database must not have
 * the app's tables yet: the copy stops instead of overwriting anything.
 *
 * <p>Run by {@code cloud/copy-to-aiven.sh}, which asks for Aiven's "Service URI"
 * (mysql://avnadmin:PASSWORD@HOST:PORT/defaultdb?ssl-mode=REQUIRED) and passes it in the variable
 * RDV_TARGET_URI, so the password never appears on the screen or in a file.
 */
public final class DbCopy {
    private DbCopy() {}

    /** An online database: the JDBC address (without the password), the user and the password. */
    record Target(String jdbcUrl, String user, String password) {}

    /** Reads Aiven's "Service URI" (mysql://user:password@host:port/database?ssl-mode=REQUIRED). */
    static Target parse(String serviceUri) {
        URI u = URI.create(serviceUri.strip());
        if (!"mysql".equals(u.getScheme()) || u.getHost() == null || u.getRawUserInfo() == null) {
            throw new IllegalArgumentException("This is not a MySQL service URI (mysql://user:password@host:port/database).");
        }
        String[] userInfo = u.getRawUserInfo().split(":", 2);
        String database = u.getPath() == null || u.getPath().length() < 2 ? "defaultdb" : u.getPath().substring(1);
        String url = "jdbc:mysql://" + u.getHost() + ":" + (u.getPort() > 0 ? u.getPort() : 3306) + "/" + database
                + "?sslMode=REQUIRED&serverTimezone=Africa/Algiers&characterEncoding=UTF-8";
        return new Target(url, decode(userInfo[0]), userInfo.length > 1 ? decode(userInfo[1]) : "");
    }

    private static String decode(String s) { return URLDecoder.decode(s, StandardCharsets.UTF_8); }

    public static void main(String[] args) throws Exception {
        String uri = System.getenv("RDV_TARGET_URI");
        if (uri == null || uri.isBlank()) {
            System.out.println("Set RDV_TARGET_URI to the online database's service URI (cloud/copy-to-aiven.sh does it).");
            System.exit(1);
        }
        Target t = parse(uri);
        try (Connection from = Db.get();
             Connection to = DriverManager.getConnection(t.jdbcUrl(), t.user(), t.password())) {
            copy(from, to);
            System.out.println();
            System.out.println("Done. For Render and for db.properties, the database address is:");
            System.out.println("  " + t.jdbcUrl());
            System.out.println("  user: " + t.user() + "   (the password is the one in Aiven's page)");
        }
    }

    /** Copies every table of {@code from} into {@code to}; returns the number of rows copied. */
    static long copy(Connection from, Connection to) throws SQLException {
        List<String> tables = new ArrayList<>();
        try (Statement s = from.createStatement();
             ResultSet r = s.executeQuery("SELECT table_name FROM information_schema.tables "
                     + "WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE' ORDER BY table_name")) {
            while (r.next()) tables.add(r.getString(1));
        }
        List<String> existing = new ArrayList<>();
        try (Statement s = to.createStatement();
             ResultSet r = s.executeQuery("SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()")) {
            while (r.next()) if (tables.contains(r.getString(1))) existing.add(r.getString(1));
        }
        if (!existing.isEmpty()) {
            throw new SQLException("The online database already has the app's tables (" + String.join(", ", existing)
                    + "). Nothing was copied, so nothing is overwritten.");
        }

        long total = 0;
        try (Statement s = to.createStatement()) {
            s.execute("SET FOREIGN_KEY_CHECKS = 0");         // tables reference each other: any order works then
        }
        to.setAutoCommit(false);
        try {
            for (String table : tables) {
                String create;
                try (Statement s = from.createStatement(); ResultSet r = s.executeQuery("SHOW CREATE TABLE `" + table + "`")) {
                    r.next();
                    create = r.getString(2);
                }
                try (Statement s = to.createStatement()) {
                    s.execute(create);
                }
                long rows = copyRows(from, to, table);
                to.commit();
                total += rows;
                System.out.printf("  %-28s %6d rows%n", table, rows);
            }
        } catch (SQLException e) {
            to.rollback();
            throw e;
        } finally {
            to.setAutoCommit(true);
            try (Statement s = to.createStatement()) {
                s.execute("SET FOREIGN_KEY_CHECKS = 1");
            }
        }
        return total;
    }

    private static long copyRows(Connection from, Connection to, String table) throws SQLException {
        long count = 0;
        try (Statement s = from.createStatement(); ResultSet r = s.executeQuery("SELECT * FROM `" + table + "`")) {
            ResultSetMetaData m = r.getMetaData();
            int n = m.getColumnCount();
            StringBuilder cols = new StringBuilder(), marks = new StringBuilder();
            for (int i = 1; i <= n; i++) {
                cols.append(i > 1 ? ", " : "").append('`').append(m.getColumnName(i)).append('`');
                marks.append(i > 1 ? ", ?" : "?");
            }
            try (PreparedStatement insert = to.prepareStatement("INSERT INTO `" + table + "` (" + cols + ") VALUES (" + marks + ")")) {
                while (r.next()) {
                    for (int i = 1; i <= n; i++) {
                        switch (m.getColumnType(i)) {
                            // pictures (logo, avatars): the bytes as they are
                            case Types.BLOB, Types.LONGVARBINARY, Types.VARBINARY, Types.BINARY -> insert.setBytes(i, r.getBytes(i));
                            // dates and times as text: copied exactly, no time-zone shift
                            case Types.DATE, Types.TIME, Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> insert.setString(i, r.getString(i));
                            default -> insert.setObject(i, r.getObject(i));
                        }
                    }
                    insert.addBatch();
                    if (++count % 200 == 0) insert.executeBatch();
                }
                insert.executeBatch();
            }
        }
        return count;
    }
}
