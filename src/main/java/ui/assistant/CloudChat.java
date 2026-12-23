package ui.assistant;

import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import model.User;
import ui.common.I18n;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One conversation with a free online model: Groq or Google Gemini. Both accept the same
 * "chat completions" request (the format made popular by OpenAI), so one class serves both; only the
 * address, the key and the model name change.
 *
 * The free tiers have limits per minute and per day: when one is reached the service answers 429 and
 * the user is told to wait a moment. Same tools and confirmation cards as the other models
 * (see {@link AssistantChat}).
 */
public class CloudChat implements AssistantChat {

    /** The free online services the assistant can use. */
    public enum Provider {
        GROQ("groq", "Groq", "https://api.groq.com/openai/v1/chat/completions", "openai/gpt-oss-120b", "console.groq.com/keys"),
        GEMINI("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
                "gemini-2.5-flash", "aistudio.google.com/apikey");

        public final String id, title, url, defaultModel, keyPage;

        Provider(String id, String title, String url, String defaultModel, String keyPage) {
            this.id = id;
            this.title = title;
            this.url = url;
            this.defaultModel = defaultModel;
            this.keyPage = keyPage;
        }

        public static Provider of(String id) {
            for (Provider p : values()) if (p.id.equals(id)) return p;
            return null;
        }
    }

    private static final int MAX_STEPS = 10;                 // tool round-trips per user message
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Provider provider;
    private final User user;
    private final AssistantTools tools;
    private final ArrayNode toolDefinitions;
    private final List<ObjectNode> history = new ArrayList<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "assistant-cloud");
        t.setDaemon(true);
        return t;
    });
    private int turnStart;                                  // history size before the current user message

    /** A problem to show to the user as it is. */
    private static class ServiceException extends Exception {
        ServiceException(String message) { super(message); }
    }

    public CloudChat(Provider provider, User user) {
        this.provider = provider;
        this.user = user;
        this.tools = new AssistantTools(user);
        this.toolDefinitions = toFunctionTools(tools.definitions());
    }

    @Override public void reset() {
        worker.execute(history::clear);
    }

    @Override public void send(String text, Listener ui) {
        worker.execute(() -> {
            ui.busy(true);
            turnStart = history.size();
            try {
                history.add(message("user", text));
                run(ui);
            } catch (ServiceException ex) {
                dropLastUserTurn();
                ui.error(ex.getMessage());
            } catch (HttpTimeoutException ex) {
                dropLastUserTurn();
                ui.error(I18n.f("{0} met trop de temps à répondre. Réessayez dans un instant.", provider.title));
            } catch (IOException ex) {
                dropLastUserTurn();
                ui.error(I18n.t("Pas de connexion Internet : Maw3idi a besoin d'Internet pour répondre."));
            } catch (Exception ex) {
                dropLastUserTurn();
                ex.printStackTrace();
                ui.error(I18n.t("Maw3idi n'a pas pu répondre."));
            } finally {
                ui.busy(false);
            }
        });
    }

    private void dropLastUserTurn() {
        while (history.size() > turnStart) history.remove(history.size() - 1);
    }

    private void run(Listener ui) throws Exception {
        for (int step = 0; step < MAX_STEPS; step++) {
            JsonNode answer = callModel();
            JsonNode content = answer.path("content");
            String text = content.isTextual() ? withoutThinking(content.asText()) : "";
            JsonNode calls = answer.path("tool_calls");
            boolean hasCalls = calls.isArray() && !calls.isEmpty();

            ObjectNode kept = message("assistant", text);
            if (hasCalls) kept.set("tool_calls", calls);      // kept exactly as received (ids, signatures)
            history.add(kept);
            if (!text.isBlank()) ui.assistantText(text);
            if (!hasCalls) {
                if (text.isBlank()) ui.assistantText(I18n.t("Maw3idi n'a pas pu répondre."));
                return;
            }

            for (JsonNode call : calls) {
                String name = call.path("function").path("name").asText("");
                Map<String, Object> input = arguments(call.path("function").path("arguments"));
                ToolReply reply = input == null
                        ? new ToolReply("INVALID_JSON: the arguments could not be read. Send the call again.", true)
                        : AssistantChat.runTool(tools, name, input, ui);
                ObjectNode result = message("tool", reply.error() ? "ERROR: " + reply.text() : reply.text());
                result.put("tool_call_id", call.path("id").asText(""));
                history.add(result);
            }
        }
        ui.assistantText(I18n.t("J'ai fait beaucoup d'étapes sans terminer : reformulez votre demande, s'il vous plaît."));
    }

    /** Sends the conversation and returns the model's message (choices[0].message). */
    private JsonNode callModel() throws Exception {
        String key = ApiKeyStore.cloudKey(provider.id);
        if (key == null) throw new ServiceException(I18n.f("Ajoutez une clé {0} dans « Modèle IA ».", provider.title));
        String model = ApiKeyStore.cloudModel(provider.id, provider.defaultModel);

        ObjectNode body = JSON.createObjectNode();
        body.put("model", model);
        body.put("temperature", 0.2);                        // steadier tool calls
        body.put("max_tokens", 4096);
        ArrayNode messages = body.putArray("messages");
        messages.add(message("system", AssistantChat.systemPrompt(user, describe(provider, model))
                + "\nCall tools with arguments exactly as described (dates YYYY-MM-DD, times HH:mm, ids as numbers).\n"));
        history.forEach(messages::add);
        body.set("tools", toolDefinitions);
        String json = JSON.writeValueAsString(body);

        // a badly formed tool call from the model (Groq: "tool_use_failed") is simply asked again
        for (int attempt = 0; ; attempt++) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(provider.url))
                    .timeout(Duration.ofSeconds(90))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + key)
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int code = response.statusCode();
            if (code == 200) {
                JsonNode choice = JSON.readTree(response.body()).path("choices").path(0);
                return choice.path("message");
            }
            System.err.println(provider.title + " " + code + ": " + response.body());
            if (code == 400 && response.body().contains("tool_use_failed") && attempt < 2) continue;
            throw new ServiceException(switch (code) {
                case 401, 403 -> I18n.f("La clé {0} est refusée. Vérifiez-la dans « Modèle IA ».", provider.title);
                case 429 -> I18n.f("Limite gratuite de {0} atteinte pour le moment. Attendez une minute, ou choisissez un autre modèle dans « Modèle IA ».", provider.title);
                case 404 -> I18n.f("Le modèle {0} n'existe pas chez {1}. Changez son nom dans « Modèle IA ».", model, provider.title);
                default -> I18n.f("Le service {0} a renvoyé une erreur. Réessayez plus tard.", provider.title);
            });
        }
    }

    /** Tool arguments: a JSON text (sometimes an object). Null if unreadable. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> arguments(JsonNode args) {
        try {
            if (args.isTextual()) args = args.asText().isBlank() ? JSON.createObjectNode() : JSON.readTree(args.asText());
            if (args.isMissingNode() || args.isNull()) return Map.of();
            if (!args.isObject()) return null;
            return JSON.convertValue(args, Map.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private static String withoutThinking(String text) {
        return text.replaceAll("(?s)<think>.*?</think>", "").strip();
    }

    private static ObjectNode message(String role, String content) {
        ObjectNode m = JSON.createObjectNode();
        m.put("role", role);
        m.put("content", content);
        return m;
    }

    /** The same tools as for Claude, written as "function" tools with a JSON schema. */
    static ArrayNode toFunctionTools(List<Tool> definitions) {
        ObjectMapper sdk = ObjectMappers.jsonMapper();
        ArrayNode out = JSON.createArrayNode();
        for (Tool t : definitions) {
            ObjectNode function = JSON.createObjectNode();
            function.put("name", t.name());
            function.put("description", t.description().orElse(""));
            function.set("parameters", sdk.valueToTree(t.inputSchema()));
            ObjectNode wrapper = JSON.createObjectNode();
            wrapper.put("type", "function");
            wrapper.set("function", function);
            out.add(wrapper);
        }
        return out;
    }

    /** What the model is, in words the assistant can repeat ("gpt-oss-120b, an open model released by OpenAI, hosted by Groq"). */
    static String describe(Provider p, String model) {
        String name = model.contains("/") ? model.substring(model.lastIndexOf('/') + 1) : model;
        String maker = model.startsWith("openai/") ? ", an open model released by OpenAI (it is not GPT-4)"
                : model.startsWith("meta-llama/") || model.startsWith("llama") ? ", an open model by Meta"
                : model.startsWith("qwen") ? ", an open model by Alibaba"
                : model.startsWith("gemini") ? ", a model by Google" : "";
        String host = p == Provider.GROQ
                ? "hosted on the servers of Groq (a company that runs open models fast; Groq is not Grok, the chatbot of xAI)"
                : "provided by " + p.title;
        return "the model " + name + maker + ", " + host;
    }
}
