package model;

import java.time.LocalDate;

/** A public holiday set by the administrator: every service is closed that day. */
public record Holiday(LocalDate day, String name) {}
