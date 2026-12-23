package model;

import java.time.LocalDateTime;

/**
 * One message for one user, e.g. "Votre rendez-vous RDV-0018 est confirmé."
 * {@code kind} is APPOINTMENT, REQUEST, ACCOUNT or ANNOUNCEMENT; {@code target} is the menu key opened on
 * click (may be null). For an announcement, {@code detail} is its full text and {@code important} its flag.
 */
public record Notification(int id, int userId, String kind, String message, String target,
                           LocalDateTime createdAt, boolean read, String detail, boolean important) {

    public static final String APPOINTMENT = "APPOINTMENT";
    public static final String REQUEST = "REQUEST";
    public static final String ACCOUNT = "ACCOUNT";
    public static final String ANNOUNCEMENT = "ANNOUNCEMENT";
    public static final String REMINDER = "REMINDER";        // "Rappel : votre rendez-vous … est demain"
    public static final String SUPPORT = "SUPPORT";          // help requests between students and the support team

    public boolean isAnnouncement() { return ANNOUNCEMENT.equals(kind); }
}
