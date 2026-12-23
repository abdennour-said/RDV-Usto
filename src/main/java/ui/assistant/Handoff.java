package ui.assistant;

/**
 * The conversation shown in this window's assistant, as plain text ("Lina : …" / "Assistant : …"), kept so
 * that "Parler au support" (the button or the assistant's contact_support tool) can attach it to the help
 * request: the student does not have to explain again. One person is signed in per window.
 */
final class Handoff {
    private Handoff() {}

    private static final int MAX = 20_000;                    // a long conversation keeps its end
    private static final StringBuilder text = new StringBuilder();

    static synchronized void clear() { text.setLength(0); }

    static synchronized void add(String who, String line) {
        if (line == null || line.isBlank()) return;
        if (text.length() > 0) text.append("\n\n");
        text.append(who).append(" : ").append(line.strip());
        if (text.length() > MAX) text.delete(0, text.length() - MAX);
    }

    /** The conversation, or null when nothing was said yet. */
    static synchronized String transcript() { return text.length() == 0 ? null : text.toString(); }

    /** The student's last message (a starting subject for the request), or "". */
    static synchronized String lastFrom(String who) {
        int i = text.lastIndexOf(who + " : ");
        if (i < 0) return "";
        int end = text.indexOf("\n\n", i);
        return text.substring(i + who.length() + 3, end < 0 ? text.length() : end).strip();
    }
}
