package model;

import java.time.LocalDate;
import java.time.LocalTime;

public record Availability(int id, int serviceId, LocalDate slotDate,
                           LocalTime startTime, LocalTime endTime,
                           int capacity, boolean blocked) {}