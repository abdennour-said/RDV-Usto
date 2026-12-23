package model;

import java.time.LocalDateTime;

/** A student's opinion of a finished appointment: 1 to 5 stars and an optional comment. */
public record Rating(int appointmentId, String reference, String studentName, int stars, String comment,
                     LocalDateTime createdAt) {}
