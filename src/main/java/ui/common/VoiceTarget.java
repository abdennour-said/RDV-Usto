package ui.common;

/**
 * Something that can listen to the user's voice (the assistant's conversation). The window's voice
 * shortcut (Ctrl+Maj+V) calls it: start listening, or stop listening / stop speaking when it already does.
 */
public interface VoiceTarget {
    void toggleVoice();

    /** The shortcut, as it is said to the user. */
    static String shortcutName() {
        boolean mac = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac");
        return mac ? "⌃⇧V" : "Ctrl+Maj+V";
    }
}
