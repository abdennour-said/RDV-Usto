package ui.assistant;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.ToolResultBlockParam;
import com.anthropic.models.messages.ToolUseBlock;
import model.User;
import ui.common.I18n;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One conversation with Claude (Anthropic API, paid credit) for the signed-in user, kept in memory
 * while the window is open. Each message runs on a background thread (see {@link AssistantChat}).
 */
public class ClaudeChat implements AssistantChat {
    private static final String MODEL = "claude-haiku-5-5";          // cheapest Claude model
    private static final long MAX_TOKENS = 16000L;
    private static final int MAX_STEPS = 12;                 // tool round-trips per user message

    private final User user;
    private final AssistantTools tools;
    private final List<Tool> toolDefinitions;
    private final List<MessageParam> history = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "assistant");
        t.setDaemon(true);
        return t;
    });
    private AnthropicClient client;
    private String clientKey;
    private int turnStart;                                  // history size before the current user message

    public ClaudeChat(User user) {
        this.user = user;
        this.tools = new AssistantTools(user);
        this.toolDefinitions = tools.definitions();
    }

    @Override public void reset() {
        worker.execute(history::clear);
    }

    @Override public void send(String text, Listener ui) {
        worker.execute(() -> {
            ui.busy(true);
            turnStart = history.size();
            try {
                history.add(MessageParam.ofUser(text));
                run(ui);
            } catch (UnauthorizedException | PermissionDeniedException ex) {
                dropLastUserTurn();
                ui.error(I18n.t("La clé API est refusée. Vérifiez-la dans « Clé API » en haut de Maw3idi."));
            } catch (RateLimitException ex) {
                dropLastUserTurn();
                ui.error(I18n.t("Trop de demandes pour le moment. Réessayez dans un instant."));
            } catch (AnthropicServiceException ex) {
                dropLastUserTurn();
                System.err.println("Assistant: " + ex.getMessage());
                String m = String.valueOf(ex.getMessage()).toLowerCase(java.util.Locale.ROOT);
                if (m.contains("credit balance") || ex.statusCode() == 402) {
                    ui.error(I18n.t("Le compte Anthropic de cette clé n'a plus de crédit. Ajoutez du crédit sur console.anthropic.com (Plans & Billing), puis réessayez."));
                } else if (ex.statusCode() == 404 || m.contains("model")) {
                    ui.error(I18n.t("Ce compte Anthropic n'a pas accès au modèle de Maw3idi."));
                } else {
                    ui.error(I18n.t("Le service de Maw3idi a renvoyé une erreur. Réessayez plus tard."));
                }
            } catch (AnthropicIoException ex) {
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

    /** After a failed or refused turn, forget it so the next message starts from a valid conversation. */
    private void dropLastUserTurn() {
        while (history.size() > turnStart) history.remove(history.size() - 1);
    }

    private void run(Listener ui) throws Exception {
        for (int step = 0; step < MAX_STEPS; step++) {
            Message response = client().messages().create(params());
            StopReason stop = response.stopReason().orElse(StopReason.END_TURN);

            if (stop.equals(StopReason.REFUSAL)) {
                dropLastUserTurn();
                ui.assistantText(I18n.t("Je ne peux pas aider pour cette demande."));
                return;
            }
            history.add(response.toParam());               // keep every block (thinking included) as it came

            StringBuilder text = new StringBuilder();
            List<ToolUseBlock> calls = new ArrayList<>();
            for (ContentBlock block : response.content()) {
                block.text().ifPresent(t -> text.append(t.text()));
                block.toolUse().ifPresent(calls::add);
            }
            if (!text.toString().isBlank()) ui.assistantText(text.toString().strip());

            if (stop.equals(StopReason.MAX_TOKENS)) {
                ui.error(I18n.t("La réponse était trop longue et a été coupée."));
                if (!calls.isEmpty()) history.remove(history.size() - 1);   // never leave a tool call without its result
                return;
            }
            if (!stop.equals(StopReason.TOOL_USE) || calls.isEmpty()) return;

            // run the tools, then send every result back in one message
            List<ContentBlockParam> results = new ArrayList<>();
            for (ToolUseBlock call : calls) {
                results.add(ContentBlockParam.ofToolResult(execute(call, ui)));
            }
            history.add(MessageParam.ofUserOfContentBlockParams(results));
        }
        ui.assistantText(I18n.t("J'ai fait beaucoup d'étapes sans terminer : reformulez votre demande, s'il vous plaît."));
    }

    @SuppressWarnings("unchecked")
    private ToolResultBlockParam execute(ToolUseBlock call, Listener ui) throws Exception {
        Map<String, Object> input;
        try {
            Object raw = call._input().convert(Map.class);
            input = raw instanceof Map ? (Map<String, Object>) raw : Map.of();
        } catch (Exception ex) {
            return result(call, "INVALID_JSON: the input could not be read. Send the call again.", true);
        }
        ToolReply reply = AssistantChat.runTool(tools, call.name(), input, ui);
        return result(call, reply.text(), reply.error());
    }

    private static ToolResultBlockParam result(ToolUseBlock call, String text, boolean error) {
        return ToolResultBlockParam.builder().toolUseId(call.id()).content(text).isError(error).build();
    }

    private MessageCreateParams params() {
        MessageCreateParams.Builder b = MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(MAX_TOKENS)
                .system(AssistantChat.systemPrompt(user, "Claude (" + MODEL + "), a model made by Anthropic"))
                .messages(history);
        for (Tool t : toolDefinitions) b.addTool(t);
        return b
                .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.MEDIUM).build())
                .build();
    }

    private AnthropicClient client() {
        String key = ApiKeyStore.get();
        if (key == null) throw new IllegalStateException("no API key");
        if (client == null || !key.equals(clientKey)) {
            client = AnthropicOkHttpClient.builder().apiKey(key).build();
            clientKey = key;
        }
        return client;
    }
}
