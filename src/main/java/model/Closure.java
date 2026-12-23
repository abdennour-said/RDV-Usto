package model;

import java.time.LocalDate;

/** A period when a service is exceptionally closed (leave, training...): no booking those days. */
public record Closure(int id, int serviceId, LocalDate start, LocalDate end, String reason) {

    public boolean covers(LocalDate d) { return !d.isBefore(start) && !d.isAfter(end); }
}
