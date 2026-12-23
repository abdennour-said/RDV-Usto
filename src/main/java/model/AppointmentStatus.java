package model;

public enum AppointmentStatus {
    PENDING("En attente"),
    CONFIRMED("Confirmé"),
    IN_PROGRESS("En cours"),
    DONE("Terminé"),
    ABSENT("Absent"),
    CANCELLED("Annulé");

    private final String label;

    AppointmentStatus(String label) { this.label = label; }

    /** The label in the interface language (French in the code, translated by the interface). */
    public String label() { return Text.translate(label); }
}