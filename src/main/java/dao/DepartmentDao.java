package dao;

import model.Department;
import model.Service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * Academic departments: the administrator creates them and puts services in them; a department
 * manager manages every service of their department; students belong to one department.
 */
public class DepartmentDao {

    /** A department with its figures, for the administrator's screen. */
    public record Summary(Department department, int services, int students, String managers) {}

    public List<Department> all() throws SQLException {
        return list("SELECT id, name, description, active FROM departments ORDER BY name");
    }

    public List<Department> active() throws SQLException {
        return list("SELECT id, name, description, active FROM departments WHERE active = TRUE ORDER BY name");
    }

    public Department find(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT id, name, description, active FROM departments WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? map(rs) : null;
            }
        }
    }

    /** Every department with how many services and students it has, and its managers' names. */
    public List<Summary> summaries() throws SQLException {
        String sql = "SELECT d.id, d.name, d.description, d.active, "
                   + "(SELECT COUNT(*) FROM services s WHERE s.department_id = d.id) AS services, "
                   + "(SELECT COUNT(*) FROM users u WHERE u.department_id = d.id AND u.role = 'STUDENT') AS students, "
                   + "(SELECT GROUP_CONCAT(u.full_name ORDER BY u.full_name SEPARATOR ', ') FROM users u "
                   + "   WHERE u.department_id = d.id AND u.role = 'DEPT_MANAGER' AND u.active = TRUE) AS managers "
                   + "FROM departments d ORDER BY d.name";
        List<Summary> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(new Summary(map(rs), rs.getInt("services"), rs.getInt("students"), rs.getString("managers")));
        }
        return list;
    }

    public boolean nameTaken(String name, int exceptId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM departments WHERE LOWER(name) = LOWER(?) AND id <> ?")) {
            ps.setString(1, name.strip());
            ps.setInt(2, exceptId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    public void create(String name, String description) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO departments (name, description) VALUES (?, ?)")) {
            ps.setString(1, name.strip());
            setText(ps, 2, description);
            ps.executeUpdate();
        }
    }

    public int update(int id, String name, String description, boolean active) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE departments SET name = ?, description = ?, active = ? WHERE id = ?")) {
            ps.setString(1, name.strip());
            setText(ps, 2, description);
            ps.setBoolean(3, active);
            ps.setInt(4, id);
            return ps.executeUpdate();
        }
    }

    // ---------- services of a department ----------
    /** The services of a department (active or not). */
    public List<Service> services(int departmentId) throws SQLException {
        List<Service> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT id, name, description, duration_min, location, active, icon FROM services WHERE department_id = ? ORDER BY name")) {
            ps.setInt(1, departmentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(new Service(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                        rs.getString(5), rs.getBoolean(6), rs.getString(7)));
            }
        }
        return list;
    }

    /** Every service with its department id (null = university-wide), for the administrator's screen. */
    public java.util.Map<Integer, Integer> serviceDepartments() throws SQLException {
        java.util.Map<Integer, Integer> map = new java.util.HashMap<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("SELECT id, department_id FROM services");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) map.put(rs.getInt(1), (Integer) rs.getObject(2));
        }
        return map;
    }

    /** Puts a service in a department (null = university-wide). */
    public void setServiceDepartment(int serviceId, Integer departmentId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE services SET department_id = ? WHERE id = ?")) {
            if (departmentId == null) ps.setNull(1, Types.INTEGER);
            else ps.setInt(1, departmentId);
            ps.setInt(2, serviceId);
            ps.executeUpdate();
        }
    }

    /** The department of a service (null = university-wide). */
    public Integer departmentOfService(int serviceId) throws SQLException {
        return intOrNull("SELECT department_id FROM services WHERE id = ?", serviceId);
    }

    /** The department of a student or a department manager (null = none). */
    public Integer departmentOfUser(int userId) throws SQLException {
        return intOrNull("SELECT department_id FROM users WHERE id = ?", userId);
    }

    // ---------- helpers ----------
    private List<Department> list(String sql) throws SQLException {
        List<Department> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(map(rs));
        }
        return list;
    }

    private static Integer intOrNull(String sql, int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? (Integer) rs.getObject(1) : null;
            }
        }
    }

    private static Department map(ResultSet rs) throws SQLException {
        return new Department(rs.getInt("id"), rs.getString("name"), rs.getString("description"), rs.getBoolean("active"));
    }

    private static void setText(PreparedStatement ps, int i, String text) throws SQLException {
        if (text == null || text.isBlank()) ps.setNull(i, Types.VARCHAR);
        else ps.setString(i, text.strip());
    }
}
