package web;

import model.User;
import ui.assistant.ApiKeyStore;
import ui.assistant.AssistantChat;
import ui.assistant.AssistantTools;
import ui.assistant.ClaudeChat;
import ui.assistant.CloudChat;
import ui.assistant.LocalChat;
import ui.common.I18n;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static web.Views.map;

/**
 * Maw3idi on the phone: the same assistant as on the desktop (same AI chosen by the administrator, same
 * tools, same "Confirmer / Annuler" card before any change). The phone sends a message, then asks every
 * half second for what happened (replies, a card to confirm, "done"), because the answer takes a few seconds.
 *
 * <pre>
 *   GET  /assistant/status            ready? which AI?
 *   POST /assistant/send   {text}     starts the answer
 *   GET  /assistant/events ?after=N   what happened since event N
 *   POST /assistant/confirm {yes}     the answer to the card
 *   POST /assistant/reset             a new conversation
 * </pre>
 */
final class AssistantApi {
    private AssistantApi() {}

    /** One phone's conversation: the chat, what happened (events), the card waiting for an answer. */
    static final class Run implements AssistantChat.Listener {
        final AssistantChat chat;
        final I18n.Language language;
        final List<Map<String, Object>> events = new ArrayList<>();
        volatile boolean busy;
        volatile CompletableFuture<Boolean> waiting;          // a card shown, not answered yet

        Run(User user, I18n.Language language) {
            this.chat = create(user);
            this.language = language;
        }

        private synchronized void add(Map<String, Object> e) {
            e.put("n", events.size() + 1);
            events.add(e);
        }

        synchronized List<Map<String, Object>> after(int n) {
            return new ArrayList<>(events.subList(Math.min(Math.max(n, 0), events.size()), events.size()));
        }

        @Override public void assistantText(String text) { add(map("type", "text", "text", text)); }

        @Override public void confirm(AssistantTools.Confirmation card, CompletableFuture<Boolean> answer) {
            List<List<String>> details = new ArrayList<>();
            for (String[] d : card.details()) details.add(List.of(d[0], d.length > 1 ? d[1] : ""));
            waiting = answer;
            add(map("type", "confirm", "title", card.title(), "details", details));
        }

        @Override public void actionDone(String summary, boolean ok) { add(map("type", "done", "text", summary, "ok", ok)); }

        @Override public void busy(boolean b) { busy = b; }

        @Override public void error(String message) { add(map("type", "error", "text", message)); }
    }

    /** The AI the administrator chose (like the desktop's Maw3idi page). */
    private static AssistantChat create(User user) {
        return switch (ApiKeyStore.engine()) {
            case "claude" -> new ClaudeChat(user);
            case "local" -> new LocalChat(user);
            default -> {
                CloudChat.Provider p = CloudChat.Provider.of(ApiKeyStore.engine());
                yield new CloudChat(p == null ? CloudChat.Provider.GROQ : p, user);
            }
        };
    }

    private static String engineName() {
        return switch (ApiKeyStore.engine()) {
            case "claude" -> "Claude";
            case "local" -> "Ollama";
            default -> {
                CloudChat.Provider p = CloudChat.Provider.of(ApiKeyStore.engine());
                yield p == null ? "" : p.title;
            }
        };
    }

    static Object handle(WebRequest r) throws Exception {
        if (!r.path.startsWith("/assistant/")) return WebServer.NOT_MINE;
        User me = r.user();
        WebSession s = r.session;
        switch (r.method + " " + r.path) {
            case "GET /assistant/status":
                return map("ready", ApiKeyStore.ready(), "engine", engineName(), "notice", ApiKeyStore.privacyNotice(),
                        "busy", s.assistant instanceof Run run && run.busy);
            case "POST /assistant/send": {
                if (!ApiKeyStore.ready()) throw new WebError(409, I18n.t("Pas encore disponible"));
                Run run = run(s, me);
                if (run.busy) throw new WebError(409, I18n.t("Maw3idi répond encore…"));
                String text = r.text("text", 2000);
                run.busy = true;
                Thread t = new Thread(() -> {
                    try {
                        I18n.setForWeb(run.language);         // Maw3idi answers in this phone's language
                        run.chat.send(text, run);
                    } catch (Exception e) {
                        e.printStackTrace();
                        run.error(I18n.t("Maw3idi ne peut pas répondre pour le moment."));
                    } finally {
                        run.busy = false;
                    }
                }, "maw3idi-phone");
                t.setDaemon(true);
                t.start();
                return null;
            }
            case "GET /assistant/events": {
                Run run = s.assistant instanceof Run x ? x : null;
                Integer after = r.optInteger("after");
                return map("items", run == null ? List.of() : run.after(after == null ? 0 : after),
                        "busy", run != null && run.busy);
            }
            case "POST /assistant/confirm": {
                Run run = s.assistant instanceof Run x ? x : null;
                CompletableFuture<Boolean> w = run == null ? null : run.waiting;
                if (w == null || w.isDone()) throw WebError.bad(I18n.t("Requête invalide."));
                run.waiting = null;
                w.complete(r.flag("yes"));
                return null;
            }
            case "POST /assistant/reset": {
                if (s.assistant instanceof Run run && run.busy) throw new WebError(409, I18n.t("Maw3idi répond encore…"));
                s.assistant = null;
                return null;
            }
            default:
                throw WebError.notFound();
        }
    }

    private static synchronized Run run(WebSession s, User me) {
        I18n.Language lang = I18n.language();                 // this request's language (X-Lang)
        if (s.assistant instanceof Run run && run.language == lang) return run;
        Run run = new Run(me, lang);
        s.assistant = run;
        return run;
    }
}
