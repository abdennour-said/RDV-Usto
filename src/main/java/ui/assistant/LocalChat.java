package ui.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import model.User;
import ui.common.I18n;

import java.net.ConnectException;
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
 * One conversation with the free model that runs on this computer with Ollama (https://ollama.com).
 *
 * Nothing leaves the computer and nothing is paid. Ollama must be running (its icon in the menu bar)
 * and the model downloaded once with "ollama pull qwen3:4b". It uses the same tools and the same
 * confirmation cards as Claude (see {@link AssistantChat}); only the way of calling the model changes:
 * a POST to Ollama's /api/chat with the conversation and the tool list, in JSON.
 */
public class LocalChat implements AssistantChat {
    private static final String URL = "http://localhost:11434/api/chat";
    private static final int MAX_STEPS = 8;                  // tool round-trips per user message
    private static final ObjectMapper JSON = new ObjectMapper();

    private final User user;
    private final AssistantTools tools;
    private final ArrayNode toolDefinitions;
    private final List<ObjectNode> history = new ArrayList<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "assistant-local");
        t.setDaemon(true);
        return t;
    });
    private int turnStart;                                  // history size before the current user message

    /** A problem to show to the user as it is. */
    private static class LocalModelException extends Exception {
        LocalModelException(String message) { super(message); }
    }

    public LocalChat(User user) {
        this.user = user;
        this.tools = new AssistantTools(user);
        this.toolDefinitions = CloudChat.toFunctionTools(tools.definitions());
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
            } catch (LocalModelException ex) {
                dropLastUserTurn();
                ui.error(ex.getMessage());
            } catch (ConnectException ex) {
                dropLastUserTurn();
                ui.error(I18n.t("Le modèle local ne répond pas. Ouvrez l'application Ollama, puis réessayez."));
            } catch (HttpTimeoutException ex) {
                dropLastUserTurn();
                ui.error(I18n.t("Le modèle local met trop de temps à répondre. Réessayez avec une demande plus courte."));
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
            String text = withoutThinking(answer.path("content").asText(""));
            JsonNode calls = answer.path("tool_calls");
            boolean hasCalls = calls.isArray() && !calls.isEmpty();

            ObjectNode kept = message("assistant", text);
            if (hasCalls) kept.set("tool_calls", calls);
            history.add(kept);
            if (!text.isBlank()) ui.assistantText(text);
            if (!hasCalls) {
                if (text.isBlank()) ui.assistantText(I18n.t("Maw3idi n'a pas pu répondre."));
                return;
            }

            for (JsonNode call : calls) {
                String name = call.path("function").path("name").asText("");
                ToolReply reply;
                Map<String, Object> input = arguments(call.path("function").path("arguments"));
                if (input == null) {
                    reply = new ToolReply("INVALID_JSON: the arguments could not be read. Send the call again.", true);
                } else {
                    reply = AssistantChat.runTool(tools, name, input, ui);
                }
                ObjectNode result = message("tool", reply.error() ? "ERROR: " + reply.text() : reply.text());
                result.put("tool_name", name);
                history.add(result);
            }
        }
        ui.assistantText(I18n.t("J'ai fait beaucoup d'étapes sans terminer : reformulez votre demande, s'il vous plaît."));
    }

    /** Sends the whole conversation to Ollama and returns its answer ("message" object). */
    private JsonNode callModel() throws Exception {
        String model = ApiKeyStore.localModel();
        ObjectNode body = JSON.createObjectNode();
        body.put("model", model);
        body.put("stream", false);
        body.put("think", false);                            // faster: no hidden reasoning step
        ArrayNode messages = body.putArray("messages");
        messages.add(message("system", AssistantChat.systemPrompt(user, "the open model " + model + ", running locally on this computer with Ollama (no internet needed)")
                + "\nCall tools with arguments exactly as described (dates YYYY-MM-DD, times HH:mm, ids as numbers). "
                + "When a tool result answers the question, reply to the user without calling more tools.\n"));
        history.forEach(messages::add);
        body.set("tools", toolDefinitions);
        ObjectNode options = body.putObject("options");
        options.put("temperature", 0.2);                     // steadier tool calls
        options.put("num_ctx", 8192);                        // room for the tools and the conversation

        HttpRequest request = HttpRequest.newBuilder(URI.create(URL))
                .timeout(Duration.ofSeconds(180))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404) {
            throw new LocalModelException(I18n.f("Le modèle {0} n'est pas installé. Dans le Terminal, tapez : ollama pull {0}", model));
        }
        if (response.statusCode() != 200) {
            System.err.println("Ollama " + response.statusCode() + ": " + response.body());
            throw new LocalModelException(I18n.t("Le modèle local a renvoyé une erreur."));
        }
        return JSON.readTree(response.body()).path("message");
    }

    /** Tool arguments as a map (Ollama sends an object; some models send a JSON string). Null if unreadable. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> arguments(JsonNode args) {
        try {
            if (args.isTextual()) args = JSON.readTree(args.asText());
            if (args.isMissingNode() || args.isNull()) return Map.of();
            if (!args.isObject()) return null;
            return JSON.convertValue(args, Map.class);
        } catch (Exception ex) {
            return null;
        }
    }

    /** Some models write their reasoning between <think> tags: the user only sees the answer. */
    private static String withoutThinking(String text) {
        return text.replaceAll("(?s)<think>.*?</think>", "").strip();
    }

    private static ObjectNode message(String role, String content) {
        ObjectNode m = JSON.createObjectNode();
        m.put("role", role);
        m.put("content", content);
        return m;
    }
}
