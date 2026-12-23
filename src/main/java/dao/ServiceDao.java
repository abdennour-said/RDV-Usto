package dao;

import model.Service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class ServiceDao {

    public List<Service> findAll() throws SQLException {
        String sql = "SELECT id, name, description, duration_min, location, active, icon "
                   + "FROM services WHERE active = TRUE ORDER BY id";
        List<Service> list = new ArrayList<>();
        try (Connection c = Db.get();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(map(rs));
        }
        return list;
    }

    /**
     * The active services a student may use: those of their own department, and the university-wide
     * ones (no department).
     */
    public List<Service> findForStudent(int studentId) throws SQLException {
        String sql = "SELECT id, name, description, duration_min, location, active, icon FROM services "
                   + "WHERE active = TRUE AND (department_id IS NULL "
                   + "OR department_id = (SELECT department_id FROM users WHERE id = ?)) ORDER BY id";
        List<Service> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(map(rs));
            }
        }
        return list;
    }

    public Service findById(int id) throws SQLException {
        String sql = "SELECT id, name, description, duration_min, location, active, icon FROM services WHERE id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? map(rs) : null;
            }
        }
    }

    private static Service map(ResultSet rs) throws SQLException {
        return new Service(rs.getInt("id"), rs.getString("name"), rs.getString("description"),
                rs.getInt("duration_min"), rs.getString("location"), rs.getBoolean("active"), rs.getString("icon"));
    }
}