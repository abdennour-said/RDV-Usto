package web;

/**
 * A refusal the phone shows to the user ("Ce créneau vient d'être pris", "Accès refusé"...), with the
 * HTTP status that goes with it. The message is already in the user's language.
 */
public class WebError extends RuntimeException {
    final int status;

    public WebError(int status, String message) {
        super(message);
        this.status = status;
    }

    /** 400: the request is wrong or a rule says no. */
    static WebError bad(String message) { return new WebError(400, message); }

    /** 403: this account may not do that. */
    static WebError forbidden() { return new WebError(403, ui.common.I18n.t("Accès refusé.")); }

    /** 404: nothing with this number (or not visible to this account). */
    static WebError notFound() { return new WebError(404, ui.common.I18n.t("Introuvable.")); }
}
