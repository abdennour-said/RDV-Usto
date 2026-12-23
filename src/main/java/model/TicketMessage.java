package model;

import java.time.LocalDateTime;

/**
 * One message of a help request: from the student or from a support member ({@code fromSupport}).
 * {@code internal}: a note between support members, never shown to the student.
 */
public record TicketMessage(int id, int authorId, String authorName, boolean fromSupport, String body, LocalDateTime createdAt,
                            boolean internal) {}
