package dao;

import model.Appointment;
import model.ServiceRules;
import model.Text;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Map;

/**
 * The rules every booking and every cancellation follow, in one place: the booking screen, "Mes
 * rendez-vous" and the assistant all go through the DAOs that call this class.
 *
 * Booking: the day must be within the service's horizon, not a closure nor a public holiday, the time
 * at least "min notice" hours ahead, and the student under the service's limit of coming appointments.
 * Cancelling: at least "cancel deadline" hours before the time.
 */
public final class BookingRules {
    private BookingRules() {}

    private static final ServiceSettingsDao settings = new ServiceSettingsDao();

    /** Why that day cannot be booked at all (closed, too far), or null when it can. */
    public static String dayProblem(int serviceId, LocalDate day) throws SQLException {
        ServiceRules r = settings.rules(serviceId);
        if (day.isAfter(LocalDate.now().plusDays(r.horizonDays()))) {
            return Text.translate("Ce service ouvre les réservations au plus {0} jours à l'avance.")
                    .replace("{0}", String.valueOf(r.horizonDays()));
        }
        String closed = settings.closedDays(serviceId, day, day).get(day);
        if (closed != null) return Text.translate("Le service est fermé ce jour-là : ") + closed + ".";
        return null;
    }

    /** The earliest moment a student may book (now + the service's minimum notice). */
    public static LocalDateTime earliest(int serviceId) throws SQLException {
        return LocalDateTime.now().plusHours(settings.rules(serviceId).minNoticeHours());
    }

    /** Throws a {@link BookingRuleException} with the reason when this booking breaks a rule. */
    public static void checkBooking(int studentId, int serviceId, LocalDate day, LocalTime time) throws SQLException {
        // a department's service is only for the students of that department
        DepartmentDao departments = new DepartmentDao();
        Integer serviceDept = departments.departmentOfService(serviceId);
        if (serviceDept != null && !serviceDept.equals(departments.departmentOfUser(studentId))) {
            throw new BookingRuleException(Text.translate("Ce service est réservé aux étudiants de son département."));
        }
        String problem = dayProblem(serviceId, day);
        if (problem != null) throw new BookingRuleException(problem);
        ServiceRules r = settings.rules(serviceId);
        if (LocalDateTime.of(day, time).isBefore(LocalDateTime.now().plusHours(r.minNoticeHours()))) {
            throw new BookingRuleException(Text.translate("Ce service demande de réserver au moins {0} h à l'avance.")
                    .replace("{0}", String.valueOf(r.minNoticeHours())));
        }
        if (r.maxActive() > 0 && activeCount(studentId, serviceId) >= r.maxActive()) {
            throw new BookingRuleException(Text.translate("Vous avez déjà {0} rendez-vous à venir dans ce service : c'est le maximum autorisé.")
                    .replace("{0}", String.valueOf(r.maxActive())));
        }
    }

    /** Throws a {@link BookingRuleException} when it is too late for the student to cancel. */
    public static void checkCancel(Appointment a) throws SQLException {
        ServiceRules r = settings.rules(a.serviceId());
        if (r.cancelDeadlineHours() <= 0) return;
        LocalDateTime limit = LocalDateTime.of(a.date(), a.startTime()).minusHours(r.cancelDeadlineHours());
        if (LocalDateTime.now().isAfter(limit)) {
            throw new BookingRuleException(Text.translate("Trop tard pour annuler {0} : ce service accepte les annulations jusqu'à {1} h avant.")
                    .replace("{0}", a.reference()).replace("{1}", String.valueOf(r.cancelDeadlineHours())));
        }
    }

    /** Appointments the student still has to come to at this service (pending or confirmed, from today). */
    private static int activeCount(int studentId, int serviceId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM appointments WHERE student_id = ? AND service_id = ? "
                   + "AND status IN ('PENDING','CONFIRMED') AND appt_date >= CURDATE()";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, studentId);
            ps.setInt(2, serviceId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Closed days with their reason, for the calendars (from today to the end of the horizon). */
    public static Map<LocalDate, String> closedDays(int serviceId, LocalDate from, LocalDate to) throws SQLException {
        return settings.closedDays(serviceId, from, to);
    }
}
