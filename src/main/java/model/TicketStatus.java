package model;

/** Where a help request stands: new, being handled, waiting for the student's answer, or solved. */
public enum TicketStatus {
    NEW("Nouvelle"),
    IN_PROGRESS("En cours"),
    WAITING("En attente de l'étudiant"),
    RESOLVED("Résolue");

    private final String label;

    TicketStatus(String label) { this.label = label; }

    /** The label in the interface language (French in the code, translated by the interface). */
    public String label() { return Text.translate(label); }

    public boolean open() { return this != RESOLVED; }
}
