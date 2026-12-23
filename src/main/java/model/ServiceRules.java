package model;

/**
 * The booking rules a manager sets for their service.
 *
 * @param horizonDays      students book at most this many days ahead
 * @param minNoticeHours   a time can be booked only this many hours ahead (0 = until the last minute)
 * @param maxActive        coming appointments one student may hold at the service (0 = no limit)
 * @param cancelDeadlineHours a student cancels at most this many hours before the time (0 = any time)
 * @param autoConfirm      new appointments are confirmed at once instead of waiting for the manager
 * @param instructions     "what to bring" text shown to students (null = none)
 */
public record ServiceRules(int serviceId, int horizonDays, int minNoticeHours, int maxActive,
                           int cancelDeadlineHours, boolean autoConfirm, String instructions) {

    public boolean hasInstructions() { return instructions != null && !instructions.isBlank(); }
}
