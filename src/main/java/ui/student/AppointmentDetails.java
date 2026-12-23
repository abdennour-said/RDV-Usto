package ui.student;

import model.Appointment;
import model.AppointmentStatus;
import model.Service;
import model.ServiceRules;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.ServiceIcon;
import ui.common.Theme;
import ui.common.ApptParts.DayPage;
import ui.common.ApptParts.Glyph;
import ui.common.ApptParts.Pill;
import ui.common.ApptParts.Progress;

import static ui.common.ApptParts.circled;
import static ui.common.ApptParts.column;
import static ui.common.ApptParts.fg;
import static ui.common.ApptParts.label;
import static ui.common.ApptParts.para;
import static ui.common.ApptParts.relative;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * "Mes rendez-vous": the window opened by a click on a row. A coloured header with the service, the status
 * and the day as a little calendar page; the progress of the request (sent → confirmed → finished); the place
 * and reason; the service's "what to bring" text; the receipt and calendar actions; and "Annuler ce rendez-vous"
 * apart, in red, while it can still be cancelled. Échap or "Fermer" closes it.
 */
final class AppointmentDetails {
    private AppointmentDetails() {}

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    static final int WIDTH = 580;

    /** @param cancel what "Annuler ce rendez-vous" does; null when the appointment can no longer be cancelled */
    static void show(Component parent, Appointment a, Service service, ServiceRules rules, Runnable cancel) {
        show(parent, a, service, rules, cancel, null, null);
    }

    /**
     * @param given  the student's rating of this appointment, or null
     * @param rated  run after the student rates it here (refreshes the list); null = no "Donner mon avis" button
     */
    static void show(Component parent, Appointment a, Service service, ServiceRules rules, Runnable cancel,
                     model.Rating given, Runnable rated) {
        JDialog d = build(parent, a, service, rules, cancel, given, rated);
        d.setVisible(true);
    }

    /** The window, ready but not shown (also used to check its look). */
    static JDialog build(Component parent, Appointment a, Service service, ServiceRules rules, Runnable cancel,
                         model.Rating given, Runnable rated) {
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog d = new JDialog(owner, I18n.f("Rendez-vous {0}", a.reference()), JDialog.ModalityType.APPLICATION_MODAL);

        JPanel page = new JPanel(new BorderLayout());
        page.setBackground(Theme.SURFACE);
        page.add(header(a), BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new RtlBoxLayout(body, BoxLayout.Y_AXIS));
        body.setBorder(BorderFactory.createEmptyBorder(20, 28, 8, 28));

        // where the request stands
        Progress progress = new Progress(a.status());
        progress.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(progress);
        body.add(Box.createVerticalStrut(18));

        // place and reason
        RoundedPanel facts = new RoundedPanel(14, Theme.CREAM, Theme.BORDER);
        facts.setLayout(new RtlBoxLayout(facts, BoxLayout.Y_AXIS));
        facts.setBorder(BorderFactory.createEmptyBorder(6, 16, 6, 16));
        facts.setAlignmentX(Component.LEFT_ALIGNMENT);
        boolean first = true;
        if (service != null && service.location() != null) {
            facts.add(fact(new Glyph(Glyph.PIN), I18n.t("Lieu"), I18n.data(service.location())));
            first = false;
        }
        if (a.reason() != null && !a.reason().isBlank()) {
            if (!first) facts.add(divider());
            facts.add(fact(new Glyph(Glyph.TAG), I18n.t("Motif"), I18n.data(a.reason())));
        }
        if (facts.getComponentCount() > 0) {
            facts.setMaximumSize(new Dimension(Integer.MAX_VALUE, facts.getPreferredSize().height));
            body.add(facts);
        }

        // the service's instructions
        if (rules != null && rules.hasInstructions()) {
            body.add(Box.createVerticalStrut(14));
            body.add(callout(new Glyph(Glyph.BULB), I18n.t("À prévoir pour ce rendez-vous"),
                    rules.instructions().strip(), Theme.PEACH, Theme.PRIMARY_TEXT));
        }

        // a finished appointment: the student's opinion, or the invitation to give it
        if (a.status() == AppointmentStatus.DONE && (given != null || rated != null)) {
            body.add(Box.createVerticalStrut(14));
            body.add(rating(d, parent, a, given, rated));
        }

        // the receipt and the calendar file, as two tiles
        boolean upcoming = (a.status() == AppointmentStatus.PENDING || a.status() == AppointmentStatus.CONFIRMED)
                && !a.date().isBefore(LocalDate.now());
        JPanel tiles = new JPanel(new GridLayout(1, upcoming ? 2 : 1, 12, 0));
        tiles.setOpaque(false);
        tiles.setAlignmentX(Component.LEFT_ALIGNMENT);
        model.User student = new model.User(a.studentId(), a.studentName(), null, model.Role.STUDENT, null);
        tiles.add(tile(new Glyph(Glyph.DOC), I18n.t("Justificatif PDF"), () -> ui.common.Receipt.open(a.id(), student, d)));
        if (upcoming) tiles.add(tile(new Glyph(Glyph.CAL), I18n.t("Ajouter à mon calendrier"), () -> ui.common.CalendarFile.open(a.id(), d)));
        tiles.setMaximumSize(new Dimension(Integer.MAX_VALUE, tiles.getPreferredSize().height));
        body.add(Box.createVerticalStrut(16));
        body.add(tiles);
        page.add(body, BorderLayout.CENTER);

        // bottom: the destructive action apart, on the start side; "Fermer" at the end
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(14, 22, 18, 28)));
        if (cancel != null) {
            JButton c = new JButton(I18n.t("Annuler ce rendez-vous"));
            c.setFont(Theme.font(Font.BOLD, 14));
            c.setForeground(Theme.ERROR);
            c.setFocusPainted(false);
            c.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            c.putClientProperty("FlatLaf.style", "borderWidth: 0; arc: 12; background: " + hex(Theme.SURFACE)
                    + "; hoverBackground: " + hex(Theme.ERROR_BG) + "; pressedBackground: " + hex(Theme.ERROR_BG));
            c.setPreferredSize(new Dimension(c.getPreferredSize().width + 12, 42));
            c.addActionListener(e -> {
                d.dispose();
                cancel.run();
            });
            bar.add(c, BorderLayout.LINE_START);
        }
        JButton close = Buttons.primary(I18n.t("Fermer"));
        close.setPreferredSize(new Dimension(Math.max(120, close.getPreferredSize().width + 16), 42));
        close.addActionListener(e -> d.dispose());
        bar.add(close, BorderLayout.LINE_END);
        page.add(bar, BorderLayout.SOUTH);

        d.setContentPane(page);
        d.getRootPane().setDefaultButton(close);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        page.setPreferredSize(new Dimension(WIDTH, page.getPreferredSize().height));
        d.pack();
        d.setResizable(false);
        d.setLocationRelativeTo(owner);
        return d;
    }

    // =====================================================================
    // Header: service, status, and the day as a calendar page
    // =====================================================================
    private static JPanel header(Appointment a) {
        JPanel h = new JPanel(new BorderLayout(0, 18)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth(), hh = getHeight();
                g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, w, hh, Theme.GRADIENT_END));
                g2.fillRect(0, 0, w, hh);
                g2.setColor(new Color(255, 255, 255, 22));
                g2.fill(new Ellipse2D.Float(w - 170, -90, 260, 260));
                g2.setColor(new Color(255, 255, 255, 14));
                g2.fill(new Ellipse2D.Float(-60, hh - 60, 150, 150));
                g2.dispose();
            }
        };
        h.setOpaque(false);
        h.setBorder(BorderFactory.createEmptyBorder(22, 28, 22, 28));

        // service name and reference, status pill at the end
        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.setOpaque(false);
        JLabel badge = new JLabel(ServiceIcon.forService(a.serviceId(), a.serviceName(), 22, Theme.PRIMARY_TEXT)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setHorizontalAlignment(JLabel.CENTER);
        badge.setPreferredSize(new Dimension(44, 44));
        JPanel badgeBox = new JPanel(new BorderLayout());
        badgeBox.setOpaque(false);
        badgeBox.add(badge, BorderLayout.NORTH);
        top.add(badgeBox, BorderLayout.LINE_START);
        JPanel names = column();
        names.add(label(I18n.data(a.serviceName()), Theme.font(Font.BOLD, 20), Color.WHITE));
        names.add(Box.createVerticalStrut(2));
        names.add(label(I18n.f("Référence {0}", a.reference()), Theme.font(Font.PLAIN, 13), new Color(255, 255, 255, 200)));
        top.add(names, BorderLayout.CENTER);
        JPanel pillBox = new JPanel(new BorderLayout());
        pillBox.setOpaque(false);
        pillBox.add(new Pill(a.status().label(), fg(a.status())), BorderLayout.NORTH);
        top.add(pillBox, BorderLayout.LINE_END);
        h.add(top, BorderLayout.NORTH);

        // the day: a calendar page, the full date, the time and how far away it is
        JPanel when = new JPanel(new BorderLayout(14, 0));
        when.setOpaque(false);
        when.add(new DayPage(a.date()), BorderLayout.LINE_START);
        JPanel words = column();
        String day = a.date().format(I18n.date("EEEE d MMMM yyyy"));
        day = Character.toUpperCase(day.charAt(0)) + day.substring(1);
        words.add(Box.createVerticalStrut(4));
        words.add(label(day, Theme.font(Font.BOLD, 17), Color.WHITE));
        words.add(Box.createVerticalStrut(4));
        String time = a.startTime().format(TIME) + " – " + a.startTime().plusMinutes(a.durationMin()).format(TIME)
                + "  ·  " + a.durationMin() + I18n.t(" min");
        words.add(label(time, Theme.font(Font.PLAIN, 14), new Color(255, 255, 255, 215)));
        String rel = relative(a.date());
        if (rel != null && a.status() != AppointmentStatus.CANCELLED) {
            words.add(Box.createVerticalStrut(6));
            JPanel relRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            relRow.setOpaque(false);
            relRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            relRow.add(new Pill(rel, null));
            words.add(relRow);
        }
        when.add(words, BorderLayout.CENTER);
        h.add(when, BorderLayout.CENTER);
        return h;
    }

    

    // =====================================================================
    // Progress: Demande envoyée → Confirmé → Terminé (or Annulé / Absent in red)
    // =====================================================================
    

    // =====================================================================
    // Pieces of the body
    // =====================================================================
    /** One line of the facts card: an icon in a soft circle, the name small, the value bold. */
    private static JPanel fact(Glyph icon, String name, String value) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(10, 0, 10, 0));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(circled(icon), BorderLayout.LINE_START);
        JPanel words = column();
        words.add(label(name, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        words.add(Box.createVerticalStrut(2));
        words.add(para(value, Theme.font(Font.BOLD, 14), Theme.DARK, 420));
        row.add(words, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private static JComponent divider() {
        JPanel line = new JPanel();
        line.setBackground(Theme.BORDER);
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        line.setPreferredSize(new Dimension(10, 1));
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return line;
    }

    

    /** A soft box with an accent bar on the start side: an icon, a bold title, the text. */
    private static JComponent callout(Glyph icon, String title, String text, Color bg, Color accent) {
        RoundedPanel box = new RoundedPanel(14, bg, bg) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(accent);
                int x = getComponentOrientation().isLeftToRight() ? 0 : getWidth() - 4;
                g2.setClip(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 14, 14));
                g2.fillRect(x, 0, 4, getHeight());
                g2.dispose();
            }
        };
        box.setLayout(new BorderLayout(12, 0));
        box.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        icon.color = accent;
        JPanel iconBox = new JPanel(new BorderLayout());
        iconBox.setOpaque(false);
        iconBox.add(new JLabel(icon), BorderLayout.NORTH);
        box.add(iconBox, BorderLayout.LINE_START);
        JPanel words = column();
        words.add(label(title, Theme.font(Font.BOLD, 13), accent));
        words.add(Box.createVerticalStrut(4));
        words.add(para(text, Theme.font(Font.PLAIN, 13), Theme.DARK, 430));
        box.add(words, BorderLayout.CENTER);
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, box.getPreferredSize().height));
        return box;
    }

    /** The student's stars and comment, or the invitation to rate with its button. */
    private static JComponent rating(JDialog d, Component parent, Appointment a, model.Rating given, Runnable rated) {
        RoundedPanel box = new RoundedPanel(14, given != null ? Theme.SUCCESS_BG : Theme.HIGHLIGHT, Theme.BORDER);
        box.setLayout(new BorderLayout(12, 0));
        box.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel words = column();
        if (given != null) {
            JPanel top = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            top.setOpaque(false);
            top.setAlignmentX(Component.LEFT_ALIGNMENT);
            top.add(label(I18n.t("Votre avis"), Theme.font(Font.BOLD, 13), Theme.SUCCESS));
            top.add(Box.createHorizontalStrut(10));
            JLabel st = new JLabel(ui.common.RatingDialog.starsIcon(given.stars(), 16));
            st.getAccessibleContext().setAccessibleName(given.stars() + "/5");
            top.add(st);
            words.add(top);
            if (given.comment() != null && !given.comment().isBlank()) {
                words.add(Box.createVerticalStrut(4));
                words.add(para("« " + given.comment() + " »", Theme.font(Font.PLAIN, 13), Theme.DARK, 470));
            }
        } else {
            words.add(para(I18n.t("Ce rendez-vous est terminé : donnez votre avis en un clic."),
                    Theme.font(Font.PLAIN, 13), Theme.DARK, 470));
            words.add(Box.createVerticalStrut(10));
            JButton rate = Buttons.primary(I18n.t("Donner mon avis"));
            rate.setPreferredSize(new Dimension(rate.getPreferredSize().width + 8, 38));
            rate.addActionListener(e -> {
                d.dispose();
                ui.common.RatingDialog.open(parent, new model.User(a.studentId(), a.studentName(), null, model.Role.STUDENT, null), a.id(), rated);
            });
            JPanel b = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            b.setOpaque(false);
            b.setAlignmentX(Component.LEFT_ALIGNMENT);
            b.add(rate);
            b.setMaximumSize(new Dimension(Integer.MAX_VALUE, rate.getPreferredSize().height));
            words.add(b);
        }
        box.add(words, BorderLayout.CENTER);
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, box.getPreferredSize().height));
        return box;
    }

    /** A wide action tile: icon in a circle, then the action's name. */
    private static JButton tile(Glyph icon, String text, Runnable action) {
        JButton b = Buttons.secondary(text);
        icon.color = Theme.PRIMARY_TEXT;
        b.setIcon(icon);
        b.setIconTextGap(10);
        b.setPreferredSize(new Dimension(b.getPreferredSize().width, 46));
        b.addActionListener(e -> action.run());
        return b;
    }

    // =====================================================================
    // Small line icons
    // =====================================================================
    

    // =====================================================================
    // Helpers
    // =====================================================================
    private static String hex(Color c) { return String.format("#%06X", c.getRGB() & 0xFFFFFF); }

    

    
}
