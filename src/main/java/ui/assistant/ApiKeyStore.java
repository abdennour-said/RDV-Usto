package ui.assistant;

import java.util.prefs.Preferences;

/**
 * The assistant's settings on this computer: which model answers, and the Claude API key.
 *
 * Model: a free online model (Groq or Google Gemini, with a free key), the free local model (Ollama,
 * the default) or Claude (needs an API key with credit).
 *
 * Claude API key:
 * 1. The ANTHROPIC_API_KEY environment variable, if set (developer machines).
 * 2. Otherwise the key saved on this computer from the assistant screen (Java preferences of the
 *    current macOS / Windows user). The key is never written in the code or in the database.
 */
public final class ApiKeyStore {
    private ApiKeyStore() {}

    private static final String PREF_KEY = "claude_api_key";
    private static final String PREF_ENGINE = "engine";            // "local", "groq", "gemini" or "claude"
    private static final String PREF_LOCAL_MODEL = "local_model";
    public static final String DEFAULT_LOCAL_MODEL = "qwen3:4b";

    /** Which model answers: "local" (Ollama, default), "groq", "gemini" or "claude". */
    public static String engine() {
        try {
            return node().get(PREF_ENGINE, "local");
        } catch (Exception ex) {
            return "local";
        }
    }

    public static void setEngine(String engine) {
        node().put(PREF_ENGINE, engine);
    }

    public static boolean useLocal() { return "local".equals(engine()); }

    /** The key of a free online service (Groq, Gemini), saved on this computer only. */
    public static String cloudKey(String provider) {
        try {
            String k = node().get(provider + "_key", null);
            return k == null || k.isBlank() ? null : k.trim();
        } catch (Exception ex) {
            return null;
        }
    }

    public static void saveCloudKey(String provider, String key) { node().put(provider + "_key", key.trim()); }

    public static void clearCloudKey(String provider) { node().remove(provider + "_key"); }

    public static String cloudModel(String provider, String fallback) {
        try {
            String m = node().get(provider + "_model", fallback).trim();
            return m.isEmpty() ? fallback : m;
        } catch (Exception ex) {
            return fallback;
        }
    }

    public static void saveCloudModel(String provider, String model) { node().put(provider + "_model", model.trim()); }

    /** The Ollama model name, e.g. qwen3:4b. */
    public static String localModel() {
        try {
            String m = node().get(PREF_LOCAL_MODEL, DEFAULT_LOCAL_MODEL).trim();
            return m.isEmpty() ? DEFAULT_LOCAL_MODEL : m;
        } catch (Exception ex) {
            return DEFAULT_LOCAL_MODEL;
        }
    }

    /**
     * The privacy line shown under the chat (desktop and phone): where the messages go. An online model
     * receives the messages and what the answer needs (name, appointments); the local model sends nothing out.
     */
    public static String privacyNotice() {
        String service = switch (engine()) {
            case "local" -> null;
            case "claude" -> "Claude (Anthropic)";
            default -> {
                CloudChat.Provider p = CloudChat.Provider.of(engine());
                yield p == null ? "Groq" : p.title;
            }
        };
        if (service == null) {
            return ui.common.I18n.t("Maw3idi fonctionne sur le serveur de l'université : vos messages ne sont envoyés à aucun service externe.");
        }
        return ui.common.I18n.f("Maw3idi utilise {0}, un service externe : vos messages et les informations utiles à la réponse (nom, rendez-vous) y sont envoyés. N'écrivez pas d'informations sensibles.", service);
    }

    /** True when the chosen model can answer (it has its key, or needs none). */
    public static boolean ready() {
        return switch (engine()) {
            case "local" -> true;
            case "claude" -> has();
            default -> cloudKey(engine()) != null;
        };
    }

    public static String get() {
        String env = System.getenv("ANTHROPIC_API_KEY");
        if (env != null && !env.isBlank()) return env.trim();
        try {
            String saved = node().get(PREF_KEY, null);
            return saved == null || saved.isBlank() ? null : saved.trim();
        } catch (Exception ex) {
            return null;
        }
    }

    public static boolean has() { return get() != null; }

    /** True when the key comes from the environment (it cannot be removed from the app). */
    public static boolean fromEnvironment() {
        String env = System.getenv("ANTHROPIC_API_KEY");
        return env != null && !env.isBlank();
    }

    public static void save(String key) {
        node().put(PREF_KEY, key.trim());
    }

    public static void clear() {
        node().remove(PREF_KEY);
    }

    private static Preferences node() {
        return Preferences.userNodeForPackage(ApiKeyStore.class);
    }
}
