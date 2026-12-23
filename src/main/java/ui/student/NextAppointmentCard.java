package ui.student;

import ui.common.Feedback;
import model.Appointment;
import model.AppointmentStatus;
import ui.common.CalendarFile;
import ui.common.I18n;
import ui.common.RtlBoxLayout;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;

/**
 * The coloured card at the top of "Mes rendez-vous" (USTO-Pay's balance card): the next appointment, big,
 * with "Voir le détail" and "Ajouter au calendrier". Without one, it says so and points to the booking page.
 */
public class NextAppointmentCard extends JPanel {
    private static final Color SOFT_WHITE = new Color(255, 255, 255, 215);
    private final Consumer<Appointment> details;

    public NextAppointmentCard(Consumer<Appointment> details) {
        this.details = details;
        setOpaque(false);
        setLayout(new BorderLayout(24, 0));
        setBorder(BorderFactory.createEmptyBorder(26, 30, 26, 30));
        setAlignmentX(Component.LEFT_ALIGNMENT);
        Dimension d = new Dimension(Integer.MAX_VALUE, 178);
        setMaximumSize(d);
        setPreferredSize(new Dimension(600, 178));
        setMinimumSize(new Dimension(0, 178));
        show((Appointment) null);
    }

    /** The next appointment still to come (pending or confirmed, not yet started), or null. */
    public static Appointment next(List<Appointment> all) {
        LocalDateTime now = LocalDateTime.now();
        Appointment best = null;
        for (Appointment a : all) {
            if (a.status() != AppointmentStatus.PENDING && a.status() != AppointmentStatus.CONFIRMED) continue;
            LocalDateTime at = LocalDateTime.of(a.date(), a.startTime());
            if (at.isBefore(now)) continue;
            if (best == null || at.isBefore(LocalDateTime.of(best.date(), best.startTime()))) best = a;
        }
        return best;
    }

    public void show(Appointment a) {
        removeAll();
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new RtlBoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(text(I18n.t("Prochain rendez-vous").toUpperCase(I18n.locale()), Theme.font(Font.BOLD, 12), SOFT_WHITE));
        texts.add(Box.createVerticalStrut(8));
        if (a == null) {
            texts.add(text(I18n.t("Aucun rendez-vous à venir"), Theme.font(Font.BOLD, 28), Color.WHITE));
            texts.add(Box.createVerticalStrut(8));
            texts.add(text(I18n.t("Réservez un créneau depuis « Prendre rendez-vous » dans le menu."), Theme.font(Font.PLAIN, 15), SOFT_WHITE));
            getAccessibleContext().setAccessibleName(I18n.t("Aucun rendez-vous à venir"));
        } else {
            texts.add(text(I18n.t(a.serviceName()), Theme.font(Font.BOLD, 30), Color.WHITE));
            texts.add(Box.createVerticalStrut(6));
            String when = I18n.date("EEEE d MMMM").format(a.date()) + "  ·  " + a.startTime().toString();
            texts.add(text(capital(when) + dayHint(a.date()), Theme.font(Font.BOLD, 18), Color.WHITE));
            texts.add(Box.createVerticalStrut(6));
            texts.add(text(a.reference() + "  ·  " + a.status().label(), Theme.font(Font.PLAIN, 14), SOFT_WHITE));

            JPanel actions = new JPanel();
            actions.setOpaque(false);
            actions.setLayout(new RtlBoxLayout(actions, BoxLayout.Y_AXIS));
            actions.add(Box.createVerticalGlue());
            JButton more = pill(I18n.t("Voir le détail"));
            more.addActionListener(e -> details.accept(a));
            JButton cal = pill(I18n.t("Ajouter à mon calendrier"));
            cal.addActionListener(e -> CalendarFile.open(a.id(), this));
            Dimension same = new Dimension(Math.max(more.getPreferredSize().width, cal.getPreferredSize().width), 42);
            for (JButton b : new JButton[]{more, cal}) {               // the two buttons, the same width
                b.setPreferredSize(same);
                b.setMaximumSize(same);
            }
            actions.add(more);
            actions.add(Box.createVerticalStrut(10));
            actions.add(cal);
            actions.add(Box.createVerticalGlue());
            add(actions, BorderLayout.LINE_END);
            getAccessibleContext().setAccessibleName(I18n.t("Prochain rendez-vous") + " : " + I18n.t(a.serviceName()) + ", " + when);
        }
        add(texts, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private static String dayHint(LocalDate d) {
        LocalDate today = LocalDate.now();
        if (d.equals(today)) return "  ·  " + I18n.t("Aujourd'hui");
        if (d.equals(today.plusDays(1))) return "  ·  " + I18n.t("Demain");
        return "";
    }

    private static JLabel text(String s, Font f, Color c) {
        JLabel l = new JLabel(s);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** A translucent white pill on the colour (USTO-Pay's buttons on its cards). */
    private static JButton pill(String label) {
        JButton b = new JButton(label) {
            private final Feedback.Press press = new Feedback.Press(this, 0.97);
            { addMouseListener(press.listener()); }

            @Override public void paint(Graphics g) {
                Graphics2D g2 = press.scaled(g);
                super.paint(g2);
                g2.dispose();
            }

            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int h = getHeight();
                g2.setColor(new Color(255, 255, 255, getModel().isPressed() ? 90 : getModel().isRollover() ? 70 : 46));
                g2.fillRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
                if (isFocusOwner()) {
                    g2.setColor(Color.WHITE);
                    g2.setStroke(new BasicStroke(2f));
                    g2.drawRoundRect(1, 1, getWidth() - 3, h - 3, h, h);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setFont(Theme.font(Font.BOLD, 14));
        b.setForeground(Color.WHITE);
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setOpaque(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(BorderFactory.createEmptyBorder(0, 22, 0, 22));
        Dimension d = new Dimension(Math.max(220, b.getPreferredSize().width), 42);
        b.setPreferredSize(d);
        b.setMaximumSize(d);
        b.setAlignmentX(Component.RIGHT_ALIGNMENT);
        b.getModel().addChangeListener(e -> b.repaint());
        return b;
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        if (!Theme.isDark()) {                                    // a soft coloured shadow under the card
            for (int i = 4; i >= 1; i--) {
                g2.setColor(new Color(Theme.PRIMARY.getRed(), Theme.PRIMARY.getGreen(), Theme.PRIMARY.getBlue(), 10 + (4 - i) * 6));
                g2.fillRoundRect(2, i + 1, w - 5, h - 5, 26, 26);
            }
        }
        java.awt.Shape card = new java.awt.geom.RoundRectangle2D.Float(0, 0, w - 1, h - 5, 24, 24);
        g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, w, h, Theme.GRADIENT_END));
        g2.fill(card);
        g2.clip(card);
        g2.setColor(new Color(255, 255, 255, 22));
        g2.fill(new Ellipse2D.Float(w * 0.52f, -h * 0.9f, h * 2.6f, h * 2.6f));
        g2.setColor(new Color(255, 255, 255, 14));
        g2.fill(new Ellipse2D.Float(-h * 0.6f, h * 0.45f, h * 1.6f, h * 1.6f));
        g2.dispose();
    }
}
