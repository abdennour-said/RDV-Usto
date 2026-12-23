package model;

/** An academic department (Informatique, Génie civil...): it has its own services and students. */
public record Department(int id, String name, String description, boolean active) {}
