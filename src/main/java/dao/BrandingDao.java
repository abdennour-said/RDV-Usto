package dao;

import model.Branding;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

/** The university's name and logo (table branding, one row; see database/branding.sql). */
public class BrandingDao {

    /** The saved identity, or the default one when the table is missing or empty. */
    public Branding load() {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT short_name, full_name, full_name_ar, full_name_en, logo FROM branding WHERE id = 1");
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return Branding.DEFAULT;
            return new Branding(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBytes(5));
        } catch (SQLException ex) {
            System.err.println("University name and logo not loaded (run database/branding.sql): " + ex.getMessage());
            return Branding.DEFAULT;
        }
    }

    /** Saves the names. */
    public void saveNames(String shortName, String fullName, String fullNameAr, String fullNameEn) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO branding (id, short_name, full_name, full_name_ar, full_name_en) VALUES (1, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE short_name = VALUES(short_name), full_name = VALUES(full_name), "
                + "full_name_ar = VALUES(full_name_ar), full_name_en = VALUES(full_name_en)")) {
            ps.setString(1, shortName);
            ps.setString(2, fullName);
            setOrNull(ps, 3, fullNameAr);
            setOrNull(ps, 4, fullNameEn);
            ps.executeUpdate();
        }
    }

    /** Saves the logo (PNG bytes), or null to go back to the logo shipped with the application. */
    public void saveLogo(byte[] png) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE branding SET logo = ? WHERE id = 1")) {
            if (png == null) ps.setNull(1, Types.BLOB);
            else ps.setBytes(1, png);
            ps.executeUpdate();
        }
    }

    private static void setOrNull(PreparedStatement ps, int i, String s) throws SQLException {
        if (s == null || s.isBlank()) ps.setNull(i, Types.VARCHAR);
        else ps.setString(i, s.strip());
    }
}
