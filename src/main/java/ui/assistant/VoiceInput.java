package ui.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The microphone of the voice mode. {@link #start} records until the person stops talking (a short
 * silence after speech), until {@link #stop} is called, or after 30 seconds. {@link #transcribe} turns
 * the recording into text with Whisper on Groq (free, with the Groq key of the "Modèle IA" settings).
 * It understands French, Arabic and English and finds the language by itself.
 */
final class VoiceInput {
    private static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);   // what Whisper expects
    private static final String URL = "https://api.groq.com/openai/v1/audio/transcriptions";
    private static final String MODEL = "whisper-large-v3-turbo";
    private static final int MAX_SECONDS = 30, SILENCE_MS = 1400, NOTHING_SAID_MS = 8000;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private volatile boolean recording;
    private volatile TargetDataLine line;

    boolean isRecording() { return recording; }

    /**
     * Starts recording in the background. {@code done} receives the WAV recording (null when nothing was
     * said); {@code failed} receives the error when there is no microphone or access to it was refused.
     */
    void start(Consumer<byte[]> done, Consumer<Exception> failed) {
        if (recording) return;
        recording = true;
        Thread t = new Thread(() -> {
            try {
                done.accept(record());
            } catch (Exception ex) {
                failed.accept(ex);
            } finally {
                recording = false;
            }
        }, "voice-input");
        t.setDaemon(true);
        t.start();
    }

    /** Stops now: what was said so far is kept. */
    void stop() {
        recording = false;
        TargetDataLine l = line;
        if (l != null) l.stop();
    }

    private byte[] record() throws LineUnavailableException, IOException {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
        if (!AudioSystem.isLineSupported(info)) throw new LineUnavailableException("no microphone");
        TargetDataLine l = (TargetDataLine) AudioSystem.getLine(info);
        l.open(FORMAT);
        line = l;
        l.start();
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        byte[] chunk = new byte[3200];                    // 100 ms
        double noise = -1;                                // background level, measured during the first 300 ms
        boolean spoke = false;
        long quietSince = -1, elapsed = 0;
        try {
            while (recording && elapsed < MAX_SECONDS * 1000L) {
                int n = l.read(chunk, 0, chunk.length);
                if (n <= 0) break;
                pcm.write(chunk, 0, n);
                elapsed += 100;
                double level = rms(chunk, n);
                if (elapsed <= 300) {
                    noise = Math.max(noise, level);
                    continue;
                }
                double threshold = Math.max(450, noise * 2.5);
                if (level > threshold) {
                    spoke = true;
                    quietSince = -1;
                } else if (spoke) {
                    if (quietSince < 0) quietSince = elapsed;
                    if (elapsed - quietSince >= SILENCE_MS) break;          // they stopped talking
                } else if (elapsed >= NOTHING_SAID_MS) {
                    break;                                                 // nothing said
                }
            }
        } finally {
            l.stop();
            l.close();
            line = null;
        }
        if (!spoke && pcm.size() < 32000) return null;    // nothing (and less than a second): no request
        return wav(pcm.toByteArray());
    }

    private static double rms(byte[] b, int n) {
        long sum = 0;
        int samples = n / 2;
        for (int i = 0; i + 1 < n; i += 2) {
            int s = (short) ((b[i] & 0xFF) | (b[i + 1] << 8));
            sum += (long) s * s;
        }
        return samples == 0 ? 0 : Math.sqrt(sum / (double) samples);
    }

    private static byte[] wav(byte[] pcm) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(pcm), FORMAT, pcm.length / FORMAT.getFrameSize())) {
            AudioSystem.write(in, AudioFileFormat.Type.WAVE, out);
        }
        return out.toByteArray();
    }

    /**
     * The words of the recording, or "" when nothing understandable was said.
     * @throws IOException with a message for the person (no key, no internet, refused key)
     */
    String transcribe(byte[] wav) throws IOException, InterruptedException {
        String key = ApiKeyStore.cloudKey("groq");
        if (key == null || key.isBlank()) throw new IOException(ui.common.I18n.t(
                "Le mode vocal a besoin d'une clé Groq gratuite : l'administrateur l'ajoute dans « Assistant › Modèle IA »."));
        String boundary = "----rdvusto" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        field(body, boundary, "model", MODEL);
        field(body, boundary, "response_format", "json");
        field(body, boundary, "temperature", "0");
        // a few words of the app help Whisper spell them right
        field(body, boundary, "prompt", "RDV USTO, USTO-MB, rendez-vous, Scolarité, attestation, relevé de notes, موعد, مصلحة.");
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\n"
                + "Content-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(wav);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder(URI.create(URL))
                .timeout(Duration.ofSeconds(40))
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new IOException(ui.common.I18n.t("Pas de connexion internet : la reconnaissance vocale n'a pas pu être faite."), ex);
        }
        if (response.statusCode() == 401) throw new IOException(ui.common.I18n.t("La clé Groq est refusée : l'administrateur doit la vérifier dans « Maw3idi › Modèle IA »."));
        if (response.statusCode() == 429) throw new IOException(ui.common.I18n.t("Trop de demandes vocales pour le moment : réessayez dans une minute."));
        if (response.statusCode() / 100 != 2) throw new IOException(ui.common.I18n.t("La reconnaissance vocale a échoué (code ") + response.statusCode() + ").");
        JsonNode json = new ObjectMapper().readTree(response.body());
        String text = json.path("text").asText("").strip();
        return looksLikeNothing(text) ? "" : text;
    }

    /** Whisper sometimes "hears" these in a silent recording. */
    private static boolean looksLikeNothing(String t) {
        String s = t.toLowerCase().replaceAll("[\\p{Punct}\\s]", "");
        return s.isEmpty() || s.equals("merci") || s.equals("thankyou") || s.equals("thanksforwatching")
                || s.equals("soustitragestfrorg") || s.equals("sousttitresréalisésparlacommunautédamaraorg");
    }

    private static void field(ByteArrayOutputStream out, String boundary, String name, String value) throws IOException {
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n")
                .getBytes(StandardCharsets.UTF_8));
    }
}
