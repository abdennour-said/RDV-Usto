package model;

/**
 * A university service. {@code icon} is the icon the administrator chose (CAP, COMPASS, BOOK, ...)
 * or null for "Automatique" (guessed from the name).
 */
public record Service(int id, String name, String description,
                      int durationMin, String location, boolean active, String icon) {}
