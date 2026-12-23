package dao;

import model.Translations;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/**
 * The Arabic and English columns of the services and departments (see database/translations.sql).
 * The French columns stay the reference: the screens look a French text up here to show it translated.
 */
public class TranslationDao {

    /**
     * Every French text that has a translation: "Scolarité" -> {"الشؤون البيداغوجية", "Registrar's office"}.
     * Index 0 is Arabic, 1 is English; either may be null.
     */
    public Map<String, String[]> all() throws SQLException {
        Map<String, String[]> map = new HashMap<>();
        try (Connection c = Db.get()) {
            read(c, "SELECT name, name_ar, name_en, description, description_ar, description_en, "
                    + "location, location_ar, location_en FROM services", map, true);
            read(c, "SELECT name, name_ar, name_en, description, description_ar, description_en "
                    + "FROM departments", map, false);
        }
        return map;
    }

    private static void read(Connection c, String sql, Map<String, String[]> map, boolean withPlace) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                put(map, rs.getString(1), rs.getString(2), rs.getString(3));
                put(map, rs.getString(4), rs.getString(5), rs.getString(6));
                if (withPlace) put(map, rs.getString(7), rs.getString(8), rs.getString(9));
            }
        }
    }

    private static void put(Map<String, String[]> map, String fr, String ar, String en) {
        if (fr == null || fr.isBlank() || (blank(ar) && blank(en))) return;
        map.put(fr.strip(), new String[]{blank(ar) ? null : ar.strip(), blank(en) ? null : en.strip()});
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    public Translations forService(int id) throws SQLException {
        return one("SELECT name_ar, name_en, description_ar, description_en, location_ar, location_en "
                + "FROM services WHERE id = ?", id, true);
    }

    public Translations forDepartment(int id) throws SQLException {
        return one("SELECT name_ar, name_en, description_ar, description_en FROM departments WHERE id = ?", id, false);
    }

    private static Translations one(String sql, int id, boolean withPlace) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Translations.NONE;
                return new Translations(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        withPlace ? rs.getString(5) : null, withPlace ? rs.getString(6) : null);
            }
        }
    }

    /** Saves the translations of the service called {@code frenchName} (names are unique). */
    public void saveService(String frenchName, Translations t) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE services SET name_ar = ?, name_en = ?, description_ar = ?, description_en = ?, "
                + "location_ar = ?, location_en = ? WHERE name = ?")) {
            ps.setString(1, clean(t.nameAr()));
            ps.setString(2, clean(t.nameEn()));
            ps.setString(3, clean(t.descriptionAr()));
            ps.setString(4, clean(t.descriptionEn()));
            ps.setString(5, clean(t.locationAr()));
            ps.setString(6, clean(t.locationEn()));
            ps.setString(7, frenchName);
            ps.executeUpdate();
        }
    }

    /** Saves the translations of the department called {@code frenchName} (names are unique). */
    public void saveDepartment(String frenchName, Translations t) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE departments SET name_ar = ?, name_en = ?, description_ar = ?, description_en = ? WHERE name = ?")) {
            ps.setString(1, clean(t.nameAr()));
            ps.setString(2, clean(t.nameEn()));
            ps.setString(3, clean(t.descriptionAr()));
            ps.setString(4, clean(t.descriptionEn()));
            ps.setString(5, frenchName);
            ps.executeUpdate();
        }
    }

    /** An empty field is saved as NULL: the French text is shown. */
    private static String clean(String s) { return s == null || s.isBlank() ? null : s.strip(); }
}
