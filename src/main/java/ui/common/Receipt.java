package ui.common;

import model.Appointment;
import model.Service;
import model.ServiceRules;
import model.StudentProfile;
import model.User;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * The appointment receipt ("Justificatif de rendez-vous") as a one-page A4 PDF: the university's logo and
 * name, the reference, the status, the student, the service, the day and time, the place, the reason and
 * the service's "what to bring". It is made when asked, so it always shows the current status, in the
 * language of the interface (Arabic right to left). The page is drawn with the app's own fonts and saved
 * as a picture inside the PDF: it looks exactly like the app, in every language, with no extra library.
 */
public final class Receipt {
    private Receipt() {}

    private static final float W = 595.28f, H = 841.89f;          // A4 in points
    private static final float SCALE = 2.6f;                       // ≈ 190 dots per inch: sharp when printed
    private static final float M = 48;                             // page margin
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** Everything the receipt shows. */
    public record Data(Appointment appointment, Service service, ServiceRules rules, StudentProfile student, LocalDateTime issued,
                       String code) {}

    // =====================================================================
    // From the app: make the PDF, save it in Downloads, open it
    // =====================================================================
    /**
     * Makes the receipt of this appointment for {@code user} (only their own appointment), saves it in the
     * Downloads folder and opens it with the computer's PDF viewer.
     */
    public static void open(int appointmentId, User user, Component parent) {
        new SwingWorker<File, Void>() {
            @Override protected File doInBackground() throws Exception {
                Appointment a = new dao.AppointmentDao().findById(appointmentId);
                if (a == null || (user.role() == model.Role.STUDENT && a.studentId() != user.id())) {
                    throw new IllegalStateException(I18n.t("Ce rendez-vous n'existe plus."));
                }
                Service s = new dao.ServiceDao().findById(a.serviceId());
                ServiceRules r = new dao.ServiceSettingsDao().rules(a.serviceId());
                StudentProfile p = new dao.UserDao().profile(a.studentId());
                File out = target(a.reference());
                String code = new dao.ReceiptCodes().code(a);                 // the electronic seal's verification code
                writePdf(page(new Data(a, s, r, p, LocalDateTime.now(), code)), out, I18n.f("Justificatif {0}", a.reference()));
                return out;
            }
            @Override protected void done() {
                try {
                    File f = get();
                    if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)) {
                        java.awt.Desktop.getDesktop().open(f);
                    } else {
                        JOptionPane.showMessageDialog(parent, I18n.f("Justificatif enregistré : {0}", f.getAbsolutePath()));
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    String msg = cause instanceof IllegalStateException ? cause.getMessage()
                            : I18n.t("Le justificatif n'a pas pu être créé. Vérifiez la connexion à la base de données.");
                    JOptionPane.showMessageDialog(parent == null ? null : SwingUtilities.getWindowAncestor(parent), msg,
                            I18n.t("Justificatif"), JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    /** Downloads/Justificatif-RDV-0031.pdf (the home folder when there is no Downloads folder). */
    static File target(String reference) {
        File dir = new File(System.getProperty("user.home"), "Downloads");
        if (!dir.isDirectory()) dir = new File(System.getProperty("user.home"));
        return new File(dir, "Justificatif-" + (reference == null ? "RDV" : reference) + ".pdf");
    }

    // =====================================================================
    // The page
    // =====================================================================
    /** Colours of the paper (always light, whatever the app's theme), in the current accent. */
    private static Color deep() { return new Color(Theme.accent().deep()); }
    private static final Color INK = new Color(0x2C1A10), MUTED = new Color(0x6B5A4E), LINE = new Color(0xE4DBD0),
            PAPER = Color.WHITE, SOFT = new Color(0xF6F1EA);

    /** The A4 page drawn as a picture. */
    public static BufferedImage page(Data d) {
        BufferedImage img = new BufferedImage(Math.round(W * SCALE), Math.round(H * SCALE), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.scale(SCALE, SCALE);
        g.setColor(PAPER);
        g.fillRect(0, 0, Math.round(W) + 1, Math.round(H) + 1);
        new Painter(g, d).paint();
        g.dispose();
        return img;
    }

    private static final class Painter {
        private final Graphics2D g;
        private final Data d;
        private final boolean rtl = I18n.rtl();

        Painter(Graphics2D g, Data d) {
            this.g = g;
            this.d = d;
        }

        /** x of a block of width w that starts at the reading side (left, or right in Arabic). */
        private float start(float x, float w) { return rtl ? W - x - w : x; }

        /** Draws a line of text from the reading side, at {@code x} from that side. */
        private void text(String s, float x, float y, Font f, Color c) {
            g.setFont(f);
            g.setColor(c);
            float w = g.getFontMetrics().stringWidth(s);
            g.drawString(s, rtl ? W - x - w : x, y);
        }

        private List<String> wrap(String s, Font f, float width) {
            FontMetrics fm = g.getFontMetrics(f);
            List<String> out = new ArrayList<>();
            for (String para : s.split("\n")) {
                StringBuilder line = new StringBuilder();
                for (String word : para.split(" ")) {
                    String next = line.length() == 0 ? word : line + " " + word;
                    if (fm.stringWidth(next) > width && line.length() > 0) {
                        out.add(line.toString());
                        line = new StringBuilder(word);
                    } else line = new StringBuilder(next);
                }
                out.add(line.toString());
            }
            return out;
        }

        void paint() {
            Appointment a = d.appointment();
            // ---- header: logo, names, document title
            float y = M;
            javax.swing.Icon logo = Brand.logo(64);
            if (logo != null) {
                BufferedImage l = Brand.logoFor(256);
                g.drawImage(l, Math.round(start(M, 56)), Math.round(y), 56, 56, null);
            }
            text(Brand.shortName(), M + 70, y + 24, Theme.font(Font.BOLD, 20), INK);
            for (String line : wrap(Brand.fullNameCaps(), Theme.font(Font.PLAIN, 8), 250)) {
                text(line, M + 70, y + 40, Theme.font(Font.PLAIN, 8), MUTED);
                y += 11;
            }
            y = M + 80;
            g.setColor(deep());
            g.fill(new java.awt.geom.Rectangle2D.Float(M, y, W - 2 * M, 2));

            // ---- title and reference
            y += 40;
            text(I18n.t("JUSTIFICATIF DE RENDEZ-VOUS"), M, y, Theme.font(Font.BOLD, 10), deep());
            y += 36;
            text(a.reference() == null ? "RDV" : a.reference(), M, y, Theme.font(Font.BOLD, 34), INK);
            // status chip on the other side
            String status = a.status().label();
            Font chipFont = Theme.font(Font.BOLD, 11);
            g.setFont(chipFont);
            float cw = g.getFontMetrics().stringWidth(status) + 24, ch = 24;
            float cx = rtl ? M : W - M - cw, cy = y - 22;
            Color[] chip = chipColours(a.status());
            g.setColor(chip[0]);
            g.fill(new RoundRectangle2D.Float(cx, cy, cw, ch, ch, ch));
            g.setColor(chip[1]);
            g.drawString(status, cx + 12, cy + 16);

            // ---- details
            y += 34;
            String day = a.date().format(I18n.date("EEEE d MMMM yyyy"));
            day = Character.toUpperCase(day.charAt(0)) + day.substring(1);
            String time = a.startTime().format(TIME) + " – " + a.startTime().plusMinutes(a.durationMin()).format(TIME)
                    + "  (" + a.durationMin() + I18n.t(" min") + ")";
            List<String[]> rows = new ArrayList<>();
            StudentProfile p = d.student();
            rows.add(new String[]{I18n.t("Étudiant"), a.studentName()});
            if (p != null && p.studentNumber() != null && !p.studentNumber().isBlank()) rows.add(new String[]{I18n.t("Matricule"), p.studentNumber()});
            rows.add(new String[]{I18n.t("Service"), I18n.data(a.serviceName())});
            rows.add(new String[]{I18n.t("Date"), day});
            rows.add(new String[]{I18n.t("Horaire"), time});
            if (d.service() != null && d.service().location() != null) rows.add(new String[]{I18n.t("Lieu"), I18n.data(d.service().location())});
            rows.add(new String[]{I18n.t("Motif"), a.reason()});

            float labelW = 120, valueW = W - 2 * M - labelW - 16;
            Font lf = Theme.font(Font.PLAIN, 11), vf = Theme.font(Font.BOLD, 13);
            for (String[] r : rows) {
                g.setColor(LINE);
                g.fill(new java.awt.geom.Rectangle2D.Float(M, y, W - 2 * M, 0.8f));
                y += 20;
                text(r[0], M, y, lf, MUTED);
                List<String> lines = wrap(r[1] == null ? "—" : r[1], vf, valueW);
                float ly = y;
                for (String line : lines) {
                    text(line, M + labelW + 16, ly, vf, INK);
                    ly += 17;
                }
                y = ly + 1;
            }
            g.setColor(LINE);
            g.fill(new java.awt.geom.Rectangle2D.Float(M, y, W - 2 * M, 0.8f));

            // ---- what to bring
            ServiceRules r = d.rules();
            if (r != null && r.hasInstructions()) {
                y += 26;
                List<String> lines = wrap(r.instructions().strip(), Theme.font(Font.PLAIN, 11), W - 2 * M - 36);
                float boxH = 42 + lines.size() * 15;
                g.setColor(SOFT);
                g.fill(new RoundRectangle2D.Float(M, y, W - 2 * M, boxH, 14, 14));
                g.setColor(deep());
                g.fill(new java.awt.geom.Rectangle2D.Float(rtl ? W - M - 4 : M, y + 10, 4, boxH - 20));
                text(I18n.t("À prévoir pour ce rendez-vous"), M + 18, y + 24, Theme.font(Font.BOLD, 12), deep());
                float ly = y + 42;
                for (String line : lines) {
                    text(line, M + 18, ly, Theme.font(Font.PLAIN, 11), INK);
                    ly += 15;
                }
                y += boxH;
            }

            // ---- electronic seal and code, right after the content
            float footer = H - M - 46;
            if (d.code() != null) seal(y + 26, Math.min(124, footer - 14 - (y + 26)));

            // ---- footer: what to do with it, when it was issued
            g.setColor(LINE);
            g.fill(new java.awt.geom.Rectangle2D.Float(M, footer, W - 2 * M, 0.8f));
            float fy = footer + 14;
            for (String line : wrap(I18n.t("Présentez ce justificatif, imprimé ou sur votre téléphone, au guichet du service, cinq minutes avant l'heure. "
                    + "Pour annuler, utilisez « Mes rendez-vous » dans l'application."), Theme.font(Font.PLAIN, 8), W - 2 * M)) {
                text(line, M, fy, Theme.font(Font.PLAIN, 8), MUTED);
                fy += 11;
            }
            String issued = I18n.f("Émis le {0} à {1}", d.issued().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), d.issued().format(TIME));
            text(issued + "  ·  " + Brand.shortName() + " · " + I18n.t("Portail de rendez-vous"), M, fy + 3, Theme.font(Font.BOLD, 8), MUTED);
            g.setStroke(new BasicStroke(1f));
        }

        /**
         * The electronic seal: a round stamp drawn by the app (logo in the middle, "RDV USTO · DOCUMENT
         * ÉLECTRONIQUE" around it) and, beside it, the verification code that proves the receipt is genuine.
         */
        private void seal(float top, float size) {
            size = Math.max(90, size);
            float r = size / 2;
            float sx = rtl ? M : W - M - size, cx = sx + r, cy = top + r;
            Color ink = deep();
            Graphics2D s2 = (Graphics2D) g.create();
            s2.rotate(Math.toRadians(-8), cx, cy);                      // a stamp is never perfectly straight
            s2.setColor(new Color(ink.getRed(), ink.getGreen(), ink.getBlue(), 225));
            s2.setStroke(new BasicStroke(2.4f));
            s2.draw(new java.awt.geom.Ellipse2D.Float(cx - r, cy - r, size, size));
            s2.setStroke(new BasicStroke(0.9f));
            s2.draw(new java.awt.geom.Ellipse2D.Float(cx - r + 6, cy - r + 6, size - 12, size - 12));
            s2.draw(new java.awt.geom.Ellipse2D.Float(cx - r + 24, cy - r + 24, size - 48, size - 48));
            // the words around the ring, letter by letter
            String ring = "RDV " + Brand.shortName().toUpperCase() + " \u2022 DOCUMENT \u00c9LECTRONIQUE \u2022 ";
            Font rf = new Font(Theme.font(Font.BOLD, 8).getFamily(), Font.BOLD, 8);
            s2.setFont(rf);
            FontMetrics fm = s2.getFontMetrics();
            float textR = r - 15, total = fm.stringWidth(ring);
            double angle = -Math.PI / 2 - (total / textR) / 2;
            double scale = (2 * Math.PI * textR - 6) / total;                // the text closes the circle
            for (char ch : ring.toCharArray()) {
                float cw = fm.charWidth(ch) * (float) scale;
                double a = angle + (cw / 2) / textR;
                Graphics2D c2 = (Graphics2D) s2.create();
                c2.translate(cx + textR * Math.cos(a), cy + textR * Math.sin(a));
                c2.rotate(a + Math.PI / 2);
                c2.drawString(String.valueOf(ch), -fm.charWidth(ch) / 2f, fm.getAscent() / 2f - 1);
                c2.dispose();
                angle += cw / textR;
            }
            s2.dispose();
            BufferedImage logo = Brand.logoFor(256);
            if (logo != null) g.drawImage(logo, Math.round(cx - 24), Math.round(cy - 24), 48, 48, null);

            // between the text and the seal: the same code as a QR code, scanned at the desk
            float qr = 86, tw = W - 2 * M - size - 24 - qr - 18;
            float qx = rtl ? W - M - tw - 18 - qr : M + tw + 18, qy = top + 12;
            QrCode.draw(g, QrCode.encode(d.code()), qx, qy, qr);
            Font cap = Theme.font(Font.PLAIN, 7);
            g.setFont(cap);
            g.setColor(MUTED);
            String scan = I18n.t("À scanner au guichet");
            g.drawString(scan, qx + (qr - g.getFontMetrics().stringWidth(scan)) / 2f, qy + qr + 9);

            // beside the seal: what it is, and the code
            float tx = M;
            float ty = top + 30;
            text(I18n.t("Signature électronique"), tx, ty, Theme.font(Font.BOLD, 13), INK);
            ty += 20;
            for (String line : wrap(I18n.t("Ce justificatif est produit et scellé par le portail de rendez-vous. Le service et l'administration peuvent le vérifier avec ce code :"),
                    Theme.font(Font.PLAIN, 10), tw)) {
                text(line, tx, ty, Theme.font(Font.PLAIN, 10), MUTED);
                ty += 14;
            }
            ty += 14;
            Font codeFont = new Font(Font.MONOSPACED, Font.BOLD, 20);
            g.setFont(codeFont);
            float codeW = g.getFontMetrics().stringWidth(d.code()) + 28;
            float bx = rtl ? W - tx - codeW : tx;
            g.setColor(SOFT);
            g.fill(new RoundRectangle2D.Float(bx, ty - 22, codeW, 32, 10, 10));
            g.setColor(ink);
            g.drawString(d.code(), bx + 14, ty);
        }

        private Color[] chipColours(model.AppointmentStatus s) {
            return switch (s) {
                case CONFIRMED, DONE -> new Color[]{new Color(0xE3F1E6), new Color(0x1E6B37)};
                case CANCELLED, ABSENT -> new Color[]{new Color(0xF8E1E1), new Color(0xA12A2A)};
                default -> new Color[]{new Color(0xFBEFD9), new Color(0x8A5A0B)};
            };
        }
    }

    // =====================================================================
    // The PDF file: one A4 page holding the picture (written by hand, PDF 1.4)
    // =====================================================================
    public static void writePdf(BufferedImage page, File file, String title) throws IOException {
        byte[] jpeg = jpeg(page);
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(pdf(jpeg, page.getWidth(), page.getHeight(), title));
        }
    }

    private static byte[] jpeg(BufferedImage img) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(0.92f);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(ios);
            writer.write(null, new IIOImage(img, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    static byte[] pdf(byte[] jpeg, int pxW, int pxH, String title) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        write(out, "%PDF-1.4\n%âãÏÓ\n");
        String content = String.format(java.util.Locale.ROOT, "q %.2f 0 0 %.2f 0 0 cm /Im0 Do Q", W, H);
        String[] objects = {
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            String.format(java.util.Locale.ROOT, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 %.2f %.2f] "
                    + "/Resources << /XObject << /Im0 5 0 R >> >> /Contents 4 0 R >>", W, H),
            null,   // 4: content stream
            null,   // 5: image
            "<< /Title " + pdfString(title) + " /Producer (RDV USTO) /Creator (RDV USTO) >>"
        };
        for (int i = 0; i < objects.length; i++) {
            offsets.add(out.size());
            write(out, (i + 1) + " 0 obj\n");
            if (i == 3) {
                write(out, "<< /Length " + content.length() + " >>\nstream\n" + content + "\nendstream");
            } else if (i == 4) {
                write(out, "<< /Type /XObject /Subtype /Image /Width " + pxW + " /Height " + pxH
                        + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " + jpeg.length + " >>\nstream\n");
                out.write(jpeg);
                write(out, "\nendstream");
            } else {
                write(out, objects[i]);
            }
            write(out, "\nendobj\n");
        }
        int xref = out.size();
        write(out, "xref\n0 " + (objects.length + 1) + "\n0000000000 65535 f \n");
        for (int off : offsets) write(out, String.format("%010d 00000 n \n", off));
        write(out, "trailer\n<< /Size " + (objects.length + 1) + " /Root 1 0 R /Info 6 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
        return out.toByteArray();
    }

    /** A PDF text string: UTF-16 with its byte-order mark, so any language works in the document's title. */
    private static String pdfString(String s) {
        StringBuilder hex = new StringBuilder("<FEFF");
        for (char c : s.toCharArray()) hex.append(String.format("%04X", (int) c));
        return hex.append('>').toString();
    }

    private static void write(ByteArrayOutputStream out, String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.ISO_8859_1));
    }
}
