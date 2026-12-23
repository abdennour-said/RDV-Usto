package ui.assistant;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ui.common.I18n;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * One question, one answer, with the model chosen in "Modèle IA" (Groq, Gemini, Claude or the local model):
 * no conversation and NO tools, so the model can only write text, never change anything. Used by the
 * support team's "Proposer une réponse". Call it off the interface thread; a problem comes back as an
 * exception whose message can be shown as it is.
 */
public final class OneShot {
    private OneShot() {}

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final String CLAUDE_MODEL = "claude-haiku-5-5";

    /** A problem to show to the user as it is. */
    public static class AiException extends Exception {
        public AiException(String message) { super(message); }
    }

    /** The model's answer to {@code question}, following {@code instructions}. */
    public static String complete(String instructions, String question) throws AiException {
        try {
            String engine = ApiKeyStore.engine();
            String text = switch (engine) {
                case "claude" -> claude(instructions, question);
                case "local" -> local(instructions, question);
                default -> {
                    CloudChat.Provider p = CloudChat.Provider.of(engine);
                    yield cloud(p == null ? CloudChat.Provider.GROQ : p, instructions, question);
                }
            };
            text = text == null ? "" : text.replaceAll("(?s)<think>.*?</think>", "").strip();
            if (text.isEmpty()) throw new AiException(I18n.t("Maw3idi n'a pas pu répondre."));
            return AssistantChat.plainText(text);
        } catch (AiException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new AiException(I18n.t("Pas de connexion Internet : Maw3idi a besoin d'Internet pour répondre."));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AiException(I18n.t("Maw3idi n'a pas pu répondre."));
        } catch (Exception ex) {
            ex.printStackTrace();
            throw new AiException(I18n.t("Maw3idi n'a pas pu répondre."));
        }
    }

    private static String cloud(CloudChat.Provider p, String instructions, String question) throws Exception {
        String key = ApiKeyStore.cloudKey(p.id);
        if (key == null) throw new AiException(I18n.f("Ajoutez une clé {0} dans « Modèle IA ».", p.title));
        ObjectNode body = JSON.createObjectNode();
        body.put("model", ApiKeyStore.cloudModel(p.id, p.defaultModel));
        body.put("temperature", 0.4);
        body.put("max_tokens", 1500);
        ArrayNode messages = body.putArray("messages");
        messages.add(message("system", instructions));
        messages.add(message("user", question));
        HttpRequest request = HttpRequest.newBuilder(URI.create(p.url))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + key)
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        int code = response.statusCode();
        if (code != 200) {
            System.err.println(p.title + " " + code + ": " + response.body());
            throw new AiException(switch (code) {
                case 401, 403 -> I18n.f("La clé {0} est refusée. Vérifiez-la dans « Modèle IA ».", p.title);
                case 429 -> I18n.f("Limite gratuite de {0} atteinte pour le moment. Attendez une minute, ou choisissez un autre modèle dans « Modèle IA ».", p.title);
                default -> I18n.f("Le service {0} a renvoyé une erreur. Réessayez plus tard.", p.title);
            });
        }
        return JSON.readTree(response.body()).path("choices").path(0).path("message").path("content").asText("");
    }

    private static String local(String instructions, String question) throws Exception {
        String model = ApiKeyStore.localModel();
        ObjectNode body = JSON.createObjectNode();
        body.put("model", model);
        body.put("stream", false);
        body.put("think", false);
        ArrayNode messages = body.putArray("messages");
        messages.add(message("system", instructions));
        messages.add(message("user", question));
        body.putObject("options").put("temperature", 0.4).put("num_ctx", 8192);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:11434/api/chat"))
                .timeout(Duration.ofSeconds(180))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                .build();
        HttpResponse<String> response;
        try {
            response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException ex) {
            throw new AiException(I18n.t("Le modèle local ne répond pas. Ouvrez l'application Ollama, puis réessayez."));
        }
        if (response.statusCode() == 404) {
            throw new AiException(I18n.f("Le modèle {0} n'est pas installé. Dans le Terminal, tapez : ollama pull {0}", model));
        }
        if (response.statusCode() != 200) throw new AiException(I18n.t("Le modèle local a renvoyé une erreur."));
        JsonNode answer = JSON.readTree(response.body()).path("message");
        return answer.path("content").asText("");
    }

    private static String claude(String instructions, String question) throws Exception {
        String key = ApiKeyStore.get();
        if (key == null) throw new AiException(I18n.t("Ajoutez une clé Claude dans « Modèle IA »."));
        AnthropicClient client = AnthropicOkHttpClient.builder().apiKey(key).build();
        Message response = client.messages().create(MessageCreateParams.builder()
                .model(CLAUDE_MODEL)
                .maxTokens(1500)
                .system(instructions)
                .addUserMessage(question)
                .build());
        StringBuilder text = new StringBuilder();
        for (ContentBlock block : response.content()) block.text().ifPresent(t -> text.append(t.text()));
        return text.toString();
    }

    private static ObjectNode message(String role, String content) {
        ObjectNode m = JSON.createObjectNode();
        m.put("role", role);
        m.put("content", content);
        return m;
    }
}
