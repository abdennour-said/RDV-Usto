package model;

/** What a help request is about; chosen by the student (or guessed from the assistant conversation). */
public enum TicketCategory {
    ACCOUNT("Compte et connexion"),
    BOOKING("Réservation"),
    RECEIPT("Justificatif"),
    OTHER("Autre");

    private final String label;

    TicketCategory(String label) { this.label = label; }

    public String label() { return Text.translate(label); }

    /** A first guess from the words of a conversation (French, English or Arabic); the student can change it. */
    public static TicketCategory guess(String text) {
        if (text == null) return OTHER;
        String t = text.toLowerCase(java.util.Locale.ROOT);
        if (t.matches("(?s).*(justificatif|pdf|reçu|receipt|attestation|إثبات|وصل).*")) return RECEIPT;
        if (t.matches("(?s).*(mot de passe|connexion|connecter|compte|bloqué|password|log ?in|sign ?in|account|locked|كلمة المرور|حساب|الدخول).*")) return ACCOUNT;
        if (t.matches("(?s).*(rendez-vous|réserv|créneau|annul|appointment|book|slot|cancel|موعد|حجز).*")) return BOOKING;
        return OTHER;
    }
}
