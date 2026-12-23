package model;

import java.time.LocalDateTime;

/**
 * A student's help request to the support team. {@code transcript} is the conversation with the assistant
 * when the request came from "Parler au support" (null otherwise); {@code assignedName} is the support
 * member handling it (null while nobody took it). {@code lastFromStudent}: the student wrote last, so the
 * request is waiting for support. {@code consent}: the student allows support to look at their account (read
 * only) while the request is open. {@code transferredService}: the service it was passed on to (null: none).
 */
public record Ticket(int id, int studentId, String studentName, String studentEmail, String subject,
                     TicketCategory category, TicketStatus status, Integer assignedTo, String assignedName,
                     boolean fromAssistant, String transcript, LocalDateTime createdAt, LocalDateTime updatedAt,
                     int messages, boolean lastFromStudent, boolean consent, String transferredService,
                     Integer transferredRequestId) {

    /** "#0012", how it is named on screen and in notifications. */
    public String reference() { return reference(id); }

    public static String reference(int id) { return String.format("#%04d", id); }
}
