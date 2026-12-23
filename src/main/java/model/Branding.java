package model;

/**
 * The university's identity: short name ("USTO-MB"), full name in French, Arabic and English (the last two
 * may be null: French is shown) and the logo as PNG bytes (null = the logo shipped with the application).
 */
public record Branding(String shortName, String fullName, String fullNameAr, String fullNameEn, byte[] logo) {

    public static final Branding DEFAULT = new Branding("USTO-MB", "Université des Sciences et de la Technologie d'Oran",
            "جامعة وهران للعلوم والتكنولوجيا", "University of Science and Technology of Oran", null);
}
