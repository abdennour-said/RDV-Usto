package model;

/**
 * The Arabic and English versions of what the administrator typed for a service or a department.
 * Any of them may be null: the French text is then shown in that language. A department has no place.
 */
public record Translations(String nameAr, String nameEn,
                           String descriptionAr, String descriptionEn,
                           String locationAr, String locationEn) {

    public static final Translations NONE = new Translations(null, null, null, null, null, null);
}
