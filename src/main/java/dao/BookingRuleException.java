package dao;

import java.sql.SQLException;

/**
 * A booking or a cancellation refused by a rule (service closed, too late, too many appointments...).
 * The message is already in the interface language and can be shown to the student as it is.
 * It extends SQLException so the existing "throws SQLException" signatures stay unchanged.
 */
public class BookingRuleException extends SQLException {
    public BookingRuleException(String message) { super(message); }

    /** The rule message hidden in an exception from a background task, or null if it is another error. */
    public static String messageOf(Throwable t) {
        while (t != null) {
            if (t instanceof BookingRuleException b) return b.getMessage();
            t = t.getCause();
        }
        return null;
    }
}
