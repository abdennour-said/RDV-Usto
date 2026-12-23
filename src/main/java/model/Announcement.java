package model;

import java.time.LocalDateTime;

/**
 * A message sent by the administration or a service to students; each student receives it as a notification.
 * {@code audience} is ALL or SERVICE; {@code readCount} is how many recipients have opened it.
 */
public record Announcement(int id, String title, String body, boolean important,
                           String audience, String audienceServiceName,
                           String senderServiceName, String authorName,
                           int recipients, int readCount, LocalDateTime createdAt) {

    public static final String ALL = "ALL";
    public static final String SERVICE = "SERVICE";
    /** A department manager's audiences: every student of the department, or the students of its services. */
    public static final String DEPARTMENT = "DEPARTMENT";
    public static final String DEPT_SERVICES = "DEPT_SERVICES";

    /** "Administration" or the sender service's name. */
    public String sender() { return senderServiceName == null ? "Administration" : senderServiceName; }

    /** "Tous les étudiants" or "Étudiants · Scolarité". */
    public String audienceLabel() {
        if (DEPARTMENT.equals(audience)) return "Étudiants du département";
        if (DEPT_SERVICES.equals(audience)) return "Étudiants des services du département";
        return ALL.equals(audience) ? "Tous les étudiants" : "Étudiants · " + audienceServiceName;
    }
}
