package dao;

import model.Appointment;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * The verification code printed under the electronic seal of a receipt (e.g. "K7QF-9MZD-2XAB"). It is an
 * HMAC-SHA256 of the appointment's details (reference, student, service, date, time, length) with a secret
 * key kept in the database (platform_settings "receipt_secret", made at random the first time; nobody
 * types or sees it). So a code cannot be invented, and a receipt whose date or name was changed no longer
 * matches its code. The status is not part of it: checking a code shows the appointment's current status.
 */
public class ReceiptCodes {
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";   // no 0/O, 1/I: easy to type
    private static volatile byte[] secret;

    /** The code of this appointment: 12 characters in 3 groups. */
    public String code(Appointment a) throws SQLException {
        String data = a.id() + "|" + a.reference() + "|" + a.studentId() + "|" + a.serviceId() + "|" + a.date() + "|"
                + a.startTime() + "|" + a.durationMin();
        byte[] mac = hmac(secret(), data);
        StringBuilder s = new StringBuilder();
        long bits = 0;
        int have = 0, i = 0;
        while (s.length() < 12) {                                     // 5 bits per character, from the HMAC
            if (have < 5) {
                bits = (bits << 8) | (mac[i++] & 0xFF);
                have += 8;
            }
            s.append(ALPHABET.charAt((int) ((bits >> (have - 5)) & 31)));
            have -= 5;
        }
        return s.substring(0, 4) + "-" + s.substring(4, 8) + "-" + s.substring(8, 12);
    }

    /** What a person typed, made comparable: capitals, without spaces or dashes. */
    public static String normalize(String typed) {
        return typed == null ? "" : typed.toUpperCase().replaceAll("[^A-Z0-9]", "");
    }

    /**
     * The appointment whose receipt carries this code, among those {@code serviceId} manages (null: all
     * services, for the administrator); null when none matches (a false or altered receipt).
     */
    public Appointment find(String typed, Integer serviceId) throws SQLException {
        String wanted = normalize(typed);
        if (wanted.length() != 12) return null;
        AppointmentDao dao = new AppointmentDao();
        List<Appointment> candidates = serviceId == null ? dao.findAll() : dao.findByService(serviceId);
        for (Appointment a : new ArrayList<>(candidates)) {
            if (normalize(code(a)).equals(wanted)) return a;
        }
        return null;
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** The secret key: read from the database, or made at random and saved the first time. */
    private static synchronized byte[] secret() throws SQLException {
        if (secret != null) return secret;
        try (Connection c = Db.get()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT value FROM platform_settings WHERE name = 'receipt_secret'");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getString(1) != null && !rs.getString(1).isBlank()) {
                    secret = Base64.getDecoder().decode(rs.getString(1));
                    return secret;
                }
            }
            byte[] fresh = new byte[32];
            new SecureRandom().nextBytes(fresh);
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO platform_settings (name, value) VALUES ('receipt_secret', ?) ON DUPLICATE KEY UPDATE value = value")) {
                ps.setString(1, Base64.getEncoder().encodeToString(fresh));
                ps.executeUpdate();
            }
            // read it back: if another computer saved one at the same moment, everybody uses that one
            try (PreparedStatement ps = c.prepareStatement("SELECT value FROM platform_settings WHERE name = 'receipt_secret'");
                 ResultSet rs = ps.executeQuery()) {
                rs.next();
                secret = Base64.getDecoder().decode(rs.getString(1));
            }
        }
        return secret;
    }
}
