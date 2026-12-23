package model;

/** Which events send a notification to a manager. */
public record NotifyPrefs(boolean bookings, boolean cancellations, boolean requests) {}
