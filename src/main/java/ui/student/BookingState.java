package ui.student;

import model.Service;

import java.time.LocalDate;
import java.time.LocalTime;

public class BookingState {
    /** Who books: used by the waiting list of a full day. */
    public int studentId;
    public Service service;
    public LocalDate date;
    public LocalTime time;
    public String reason = "";
    public String notes = "";
    /** The day picked in "Mes rendez-vous" › Calendrier; cleared once the date step has used it. */
    public LocalDate wantedDate;
}