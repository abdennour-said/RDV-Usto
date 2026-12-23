package model;

public enum RequestStatus {
    NEW("Nouvelle"),
    IN_REVIEW("En cours d'examen"),
    ACCEPTED("Acceptée"),
    REJECTED("Refusée");

    private final String label;

    RequestStatus(String label) { this.label = label; }

    /** The label in the interface language (French in the code, translated by the interface). */
    public String label() { return Text.translate(label); }
}