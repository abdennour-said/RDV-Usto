package model;

import java.time.LocalDate;
import java.time.LocalTime;

public record Appointment(int id, String reference, int studentId, String studentName,
                          int serviceId, String serviceName, LocalDate date, LocalTime startTime,
                          int durationMin, String reason, AppointmentStatus status) {}