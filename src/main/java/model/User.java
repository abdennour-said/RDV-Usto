package model;

public record User(int id, String fullName, String email, Role role, Integer serviceId) {}