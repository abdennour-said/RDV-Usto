package ui.assistant;

import ui.common.I18n;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javax.swing.SwingUtilities;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The voice of the assistant: the computer's own speech (the "say" command on a Mac, Windows'
 * built-in voice on a PC, espeak on Linux). Free, no account, works without internet. Sentences are
 * read one after the other; {@link #stop} silences everything at once. Also the two short sounds that
 * tell a blind person the microphone opened and closed.
 */
final class VoiceOutput {
    private VoiceOutput() {}

    private static final ExecutorService QUEUE = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "voice-output");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicInteger GENERATION = new AtomicInteger();   // stop() cancels what is queued
    private static volatile Process current;
    private static volatile boolean speaking;

    static boolean isSpeaking() { return speaking; }

    /** Reads {@code text} aloud after what is already queued; {@code done} runs (on the interface thread) when it ends. */
    static void speak(String text, Runnable done) {
        String clean = forSpeech(text);
        int generation = GENERATION.get();
        QUEUE.submit(() -> {
            if (generation != GENERATION.get() || clean.isBlank()) {
                finish(done, generation);
                return;
            }
            speaking = true;
            try {
                Process p = start(clean);
                current = p;
                if (p != null) p.waitFor();
            } catch (Exception ex) {
                System.err.println("Speech not available: " + ex.getMessage());
            } finally {
                current = null;
                speaking = false;
            }
            finish(done, generation);
        });
    }

    private static void finish(Runnable done, int generation) {
        if (done != null && generation == GENERATION.get()) SwingUtilities.invokeLater(done);
    }

    /** Silences the voice now and forgets what was queued. */
    static void stop() {
        GENERATION.incrementAndGet();
        Process p = current;
        if (p != null) p.destroy();
    }

    private static Process start(String text) throws Exception {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        boolean arabic = text.codePoints().anyMatch(c -> Character.UnicodeBlock.of(c) == Character.UnicodeBlock.ARABIC);
        ProcessBuilder pb;
        if (os.contains("mac")) {
            String voice = arabic ? "Majed" : I18n.language() == I18n.Language.EN ? "Samantha" : "Thomas";
            pb = new ProcessBuilder("say", "-v", voice, "-r", "185");            // the text comes on standard input
        } else if (os.contains("win")) {
            pb = new ProcessBuilder("powershell", "-NoProfile", "-Command",
                    "Add-Type -AssemblyName System.Speech; $s = New-Object System.Speech.Synthesis.SpeechSynthesizer; "
                    + "[Console]::InputEncoding = [Text.Encoding]::UTF8; $s.Speak([Console]::In.ReadToEnd())");
        } else {
            String lang = arabic ? "ar" : I18n.language() == I18n.Language.EN ? "en" : "fr";
            pb = new ProcessBuilder("espeak-ng", "-v", lang, "--stdin");
        }
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process p = pb.start();
        try (OutputStream in = p.getOutputStream()) {
            in.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return p;
    }

    /** What a voice should read: no Markdown marks, no symbols read as words, short pauses instead of bullets. */
    static String forSpeech(String text) {
        if (text == null) return "";
        String s = AssistantChat.plainText(text)
                .replaceAll("\\*\\*(.+?)\\*\\*", "$1")
                .replaceAll("(?m)^\\s*#{1,4}\\s*", "")
                .replaceAll("(?m)^\\s*[-*•]\\s+", "")
                .replace("*", "").replace("_", " ").replace("`", "")
                .replace(" · ", ", ").replace("·", ", ").replace(" – ", ", ").replace(" — ", ", ")
                .replace("→", "").replace("✓", "").replace("&", I18n.t(" et "));
        return s.replaceAll("\\n+", ". ").replaceAll("\\s{2,}", " ").strip();
    }

    // =====================================================================
    // The two sounds
    // =====================================================================
    /** Rising "bip": the microphone is open, speak now. */
    static void listeningSound() { tone(660, 990, 140); }

    /** Falling "bop": the microphone is closed. */
    static void doneSound() { tone(880, 520, 140); }

    private static void tone(double from, double to, int ms) {
        Thread t = new Thread(() -> {
            try {
                AudioFormat f = new AudioFormat(44100f, 16, 1, true, false);
                int n = (int) (44100 * ms / 1000.0);
                byte[] b = new byte[n * 2];
                double phase = 0;
                for (int i = 0; i < n; i++) {
                    double freq = from + (to - from) * i / n;
                    phase += 2 * Math.PI * freq / 44100;
                    double fade = Math.min(1, Math.min(i, n - i) / (44100 * 0.01));    // no click at start and end
                    short v = (short) (Math.sin(phase) * 9000 * fade);
                    b[2 * i] = (byte) v;
                    b[2 * i + 1] = (byte) (v >> 8);
                }
                try (SourceDataLine line = AudioSystem.getSourceDataLine(f)) {
                    line.open(f);
                    line.start();
                    line.write(b, 0, b.length);
                    line.drain();
                }
            } catch (Exception ignored) {
                // no sound card: the status text still says what happens
            }
        }, "voice-tone");
        t.setDaemon(true);
        t.start();
    }
}
