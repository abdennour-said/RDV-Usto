package ui.common;

import model.Appointment;
import model.Service;
import model.ServiceRules;

import javax.swing.JOptionPane;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Desktop;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * "Ajouter à mon calendrier": the appointment as an .ics file (the standard calendar format, RFC 5545), read by
 * Calendar on a Mac, Outlook, Google Calendar and phones. Saved in Downloads next to the receipt, then opened:
 * the computer's calendar asks where to add it. Two reminders: the day before, and one hour before.
 */
public final class CalendarFile {
    private CalendarFile() {}

    /** The university's time zone: the time in the file is converted to UTC from it. */
    static final ZoneId ORAN = ZoneId.of("Africa/Algiers");
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");

    /** Makes the file in the background, saves it in Downloads and opens it. */
    public static void open(int appointmentId, Component parent) {
        new SwingWorker<File, Void>() {
            @Override protected File doInBackground() throws Exception {
                Appointment a = new dao.AppointmentDao().findById(appointmentId);
                if (a == null) throw new IllegalStateException();
                Service s = new dao.ServiceDao().findById(a.serviceId());
                ServiceRules r = new dao.ServiceSettingsDao().rules(a.serviceId());
                File out = new File(Receipt.target(a.reference()).getParentFile(), a.reference() + ".ics");
                Files.writeString(out.toPath(), ics(a, s, r, ZonedDateTime.now(ORAN)), StandardCharsets.UTF_8);
                return out;
            }
            @Override protected void done() {
                try {
                    File f = get();
                    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                        Desktop.getDesktop().open(f);                   // the calendar app offers to add it
                    } else {
                        JOptionPane.showMessageDialog(parent, I18n.f("Fichier enregistré : {0}", f.getAbsolutePath()));
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                    JOptionPane.showMessageDialog(parent, I18n.t("Le fichier du calendrier n'a pas pu être créé."),
                            I18n.t("Ajouter à mon calendrier"), JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    /** The text of the .ics file. {@code now}: when it is made (DTSTAMP). */
    public static String ics(Appointment a, Service s, ServiceRules r, ZonedDateTime now) {
        ZonedDateTime start = a.date().atTime(a.startTime()).atZone(ORAN);
        ZonedDateTime end = start.plusMinutes(a.durationMin());
        String service = I18n.data(a.serviceName());
        String place = s != null && s.location() != null && !s.location().isBlank() ? I18n.data(s.location()) : Brand.shortName();
        StringBuilder about = new StringBuilder();
        about.append(I18n.f("Référence {0}", a.reference()));
        if (a.reason() != null && !a.reason().isBlank()) about.append('\n').append(I18n.t("Motif")).append(" : ").append(a.reason());
        if (r != null && r.hasInstructions()) about.append('\n').append(I18n.t("À prévoir pour ce rendez-vous")).append(" : ").append(r.instructions().strip());
        about.append('\n').append(I18n.t("Présentez votre justificatif au guichet, cinq minutes avant l'heure."));

        StringBuilder f = new StringBuilder();
        line(f, "BEGIN:VCALENDAR");
        line(f, "VERSION:2.0");
        line(f, "PRODID:-//USTO-MB//RDV USTO//FR");
        line(f, "CALSCALE:GREGORIAN");
        line(f, "METHOD:PUBLISH");
        line(f, "BEGIN:VEVENT");
        line(f, "UID:" + a.reference() + "-" + a.id() + "@rdv-usto");
        line(f, "DTSTAMP:" + UTC.format(now.withZoneSameInstant(ZoneId.of("UTC"))));
        line(f, "DTSTART:" + UTC.format(start.withZoneSameInstant(ZoneId.of("UTC"))));
        line(f, "DTEND:" + UTC.format(end.withZoneSameInstant(ZoneId.of("UTC"))));
        line(f, "SUMMARY:" + escape(I18n.f("Rendez-vous {0} – {1}", a.reference(), service)));
        line(f, "LOCATION:" + escape(place));
        line(f, "DESCRIPTION:" + escape(about.toString()));
        line(f, "STATUS:" + (a.status() == model.AppointmentStatus.CANCELLED ? "CANCELLED" : "CONFIRMED"));
        alarm(f, "-P1D", I18n.f("Demain : rendez-vous {0}", service));
        alarm(f, "-PT1H", I18n.f("Dans une heure : rendez-vous {0}", service));
        line(f, "END:VEVENT");
        line(f, "END:VCALENDAR");
        return f.toString();
    }

    private static void alarm(StringBuilder f, String before, String text) {
        line(f, "BEGIN:VALARM");
        line(f, "ACTION:DISPLAY");
        line(f, "TRIGGER:" + before);
        line(f, "DESCRIPTION:" + escape(text));
        line(f, "END:VALARM");
    }

    /** Commas, semicolons, backslashes and line breaks are escaped in an .ics text. */
    static String escape(String s) {
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n");
    }

    /** One line, folded at 75 bytes as the standard asks (continuation lines start with a space), ending in CRLF. */
    private static void line(StringBuilder f, String text) {
        int count = 0;
        StringBuilder cur = new StringBuilder();
        boolean first = true;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int len = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            if (count + len > (first ? 75 : 74)) {
                f.append(first ? "" : " ").append(cur).append("\r\n");
                cur.setLength(0);
                count = 0;
                first = false;
            }
            cur.appendCodePoint(cp);
            count += len;
            i += Character.charCount(cp);
        }
        f.append(first ? "" : " ").append(cur).append("\r\n");
    }
}
