package ui.common;

import model.Appointment;
import model.AppointmentStatus;
import model.Service;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Justificatif PDF du rendez-vous")
class ReceiptTest {

    private static Receipt.Data sample() {
        Appointment a = new Appointment(31, "RDV-0031", 7, "Said Abdennour", 1, "Scolarité",
                LocalDate.of(2026, 12, 4), LocalTime.of(10, 30), 30, "Relevé de notes", AppointmentStatus.CONFIRMED);
        Service s = new Service(1, "Scolarité", "Inscriptions", 30, "USTO-MB · Bir El Djir, Oran", true, null);
        return new Receipt.Data(a, s, null, null, LocalDateTime.of(2026, 12, 3, 9, 0), "K7QF-9MZD-2XAB");
    }

    @Test
    @DisplayName("La page est au format A4")
    void a4() {
        BufferedImage page = Receipt.page(sample());
        assertEquals(595.28 / 841.89, page.getWidth() / (double) page.getHeight(), 0.002);
    }

    @Test
    @DisplayName("Le fichier est un PDF valide (en-tête, table des objets, fin)")
    void validPdf() throws Exception {
        java.io.File f = java.io.File.createTempFile("receipt", ".pdf");
        f.deleteOnExit();
        Receipt.writePdf(Receipt.page(sample()), f, "Justificatif RDV-0031");
        byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
        String text = new String(b, StandardCharsets.ISO_8859_1);
        assertTrue(text.startsWith("%PDF-1.4"));
        assertTrue(text.trim().endsWith("%%EOF"));
        // the "startxref" number must point exactly at the "xref" table
        int startxref = Integer.parseInt(text.substring(text.lastIndexOf("startxref") + 9, text.lastIndexOf("%%EOF")).trim());
        assertEquals("xref", text.substring(startxref, startxref + 4));
        assertTrue(b.length > 20_000 && b.length < 2_000_000, "reasonable size: " + b.length);
    }
}
