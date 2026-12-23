package ui.student;

import model.AppointmentStatus;
import model.User;
import ui.common.Buttons;
import ui.common.CalendarFile;
import ui.common.I18n;
import ui.common.Motion;
import ui.common.NavIcon;
import ui.common.Receipt;
import ui.common.RtlBoxLayout;
import ui.common.ServiceIcon;
import ui.common.SidebarMenu;
import ui.common.StatusChip;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.time.format.DateTimeFormatter;

/**
 * The page shown once the appointment is booked: a check that pops in, then the appointment as a ticket
 * (service and status, date, time, reference, motif), what happens next, and the actions: the receipt,
 * the calendar file, "Mes rendez-vous", and a new booking.
 */
final class BookedTicket {
    private static final int WIDTH = 540;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private BookedTicket() {}

    static JPanel of(BookingState s, String reference, boolean confirmed, int appointmentId, User user, Runnable again) {
        JPanel page = new JPanel(new GridBagLayout());
        page.setOpaque(false);
        JPanel box = column();
        box.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 0));

        Check check = new Check();
        box.add(center(check));
        box.add(Box.createVerticalStrut(16));
        box.add(center(label(confirmed ? I18n.t("Rendez-vous confirmé") : I18n.t("Demande envoyée"), Theme.font(Font.BOLD, 26), Theme.DARK)));
        box.add(Box.createVerticalStrut(6));
        box.add(center(label(confirmed ? I18n.t("Votre place est réservée. Retrouvez-la dans « Mes rendez-vous ».")
                                       : I18n.t("Le service doit encore la confirmer : vous serez prévenu dans vos notifications."),
                Theme.font(Font.PLAIN, 14), Theme.MUTED)));
        box.add(Box.createVerticalStrut(24));

        box.add(center(ticket(s, reference, confirmed)));
        box.add(Box.createVerticalStrut(14));
        box.add(center(label(I18n.t("Un rappel vous sera envoyé la veille du rendez-vous."), Theme.font(Font.PLAIN, 13), Theme.MUTED)));
        box.add(Box.createVerticalStrut(22));

        // actions: the two documents side by side, then the way on
        JPanel docs = new JPanel(new GridLayout(1, 2, 12, 0));
        docs.setOpaque(false);
        JButton receipt = withIcon(Buttons.secondary(I18n.t("Justificatif (PDF)")), "reports");
        receipt.addActionListener(e -> {
            if (appointmentId > 0) Receipt.open(appointmentId, user, receipt);
        });
        JButton calendar = withIcon(Buttons.secondary(I18n.t("Ajouter à mon calendrier")), "mine");
        calendar.setToolTipText(I18n.t("Un fichier .ics pour le calendrier de votre ordinateur ou de votre téléphone, avec un rappel la veille et une heure avant."));
        calendar.addActionListener(e -> {
            if (appointmentId > 0) CalendarFile.open(appointmentId, calendar);
        });
        docs.add(receipt);
        docs.add(calendar);
        box.add(center(sized(docs, 44)));
        box.add(Box.createVerticalStrut(12));
        JButton mine = Buttons.primary(I18n.t("Voir mes rendez-vous"));
        mine.addActionListener(e -> {
            SidebarMenu menu = find(SwingUtilities.getWindowAncestor(mine), SidebarMenu.class);
            if (menu != null) menu.select("mine");
        });
        box.add(center(sized(mine, 46)));
        box.add(Box.createVerticalStrut(14));
        JLabel another = label(I18n.t("Prendre un autre rendez-vous"), Theme.font(Font.BOLD, 14), Theme.ACCENT);
        another.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        another.setFocusable(true);
        another.getAccessibleContext().setAccessibleName(I18n.t("Prendre un autre rendez-vous"));
        another.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { again.run(); }
        });
        ui.common.A11y.keyboardClick(another, again);
        box.add(center(another));

        page.add(box);
        check.play();
        return page;
    }

    // ---------- the ticket ----------
    private static JComponent ticket(BookingState s, String reference, boolean confirmed) {
        Ticket t = new Ticket();
        t.setLayout(new RtlBoxLayout(t, BoxLayout.Y_AXIS));
        t.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));

        // service, place and status
        JPanel head = new JPanel(new BorderLayout(14, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel icon = new JLabel(ServiceIcon.of(s.service, 22, Theme.PRIMARY_TEXT)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.SURFACE);
                g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        icon.setHorizontalAlignment(JLabel.CENTER);
        icon.setPreferredSize(new Dimension(46, 46));
        JPanel iconHolder = new JPanel(new BorderLayout());
        iconHolder.setOpaque(false);
        iconHolder.add(icon, BorderLayout.NORTH);
        head.add(iconHolder, BorderLayout.LINE_START);
        JPanel names = column();
        names.add(label(I18n.data(s.service.name()), Theme.font(Font.BOLD, 16), Theme.DARK));
        names.add(Box.createVerticalStrut(3));
        String place = s.service.location() == null ? "" : I18n.data(s.service.location());
        names.add(label("<html><div" + I18n.htmlAlign() + " style='width:250px'>" + place.replace("<", "&lt;") + "</div></html>",
                Theme.font(Font.PLAIN, 13), Theme.MUTED));
        head.add(names, BorderLayout.CENTER);
        JPanel chipHolder = new JPanel(new BorderLayout());
        chipHolder.setOpaque(false);
        chipHolder.add(new StatusChip(confirmed ? AppointmentStatus.CONFIRMED : AppointmentStatus.PENDING), BorderLayout.NORTH);
        head.add(chipHolder, BorderLayout.LINE_END);
        t.add(head);

        t.add(Box.createVerticalStrut(Ticket.GAP_ABOVE));
        t.add(Box.createVerticalStrut(Ticket.GAP_BELOW));      // the perforated line is painted here

        // date, time, reference
        String day = s.date.format(I18n.date("EEE d MMM yyyy"));
        JPanel facts = new JPanel(new GridLayout(1, 3, 16, 0));
        facts.setOpaque(false);
        facts.setAlignmentX(Component.LEFT_ALIGNMENT);
        facts.add(fact(I18n.t("Date"), Character.toUpperCase(day.charAt(0)) + day.substring(1), Theme.DARK));
        facts.add(fact(I18n.t("Horaire"), s.time.format(HM) + " – " + s.time.plusMinutes(s.service.durationMin()).format(HM), Theme.DARK));
        facts.add(fact(I18n.t("Référence"), reference, Theme.PRIMARY_TEXT));
        facts.setMaximumSize(new Dimension(Integer.MAX_VALUE, facts.getPreferredSize().height));
        t.add(facts);
        if (s.reason != null && !s.reason.isBlank()) {
            t.add(Box.createVerticalStrut(16));
            t.add(fact(I18n.t("Motif"), s.reason, Theme.DARK));
        }
        t.setMarkY(() -> head.getHeight() + 20 + Ticket.GAP_ABOVE);
        Dimension d = t.getPreferredSize();
        t.setPreferredSize(new Dimension(WIDTH, d.height));
        t.setMaximumSize(new Dimension(WIDTH, d.height));
        return t;
    }

    /** A small grey title over its value. */
    private static JPanel fact(String title, String value, Color c) {
        JPanel p = column();
        p.add(label(title.toUpperCase(I18n.locale()), Theme.font(Font.BOLD, 11), Theme.MUTED));
        p.add(Box.createVerticalStrut(4));
        p.add(label(value, Theme.font(Font.BOLD, 15), c));
        return p;
    }

    /**
     * A card with a perforated line across it and a round notch at each end of the line, like a ticket
     * that can be torn off. Without a shadow in dark mode, a faint edge outlines it.
     */
    private static final class Ticket extends JPanel {
        static final int GAP_ABOVE = 18, GAP_BELOW = 18, NOTCH = 11;
        private java.util.function.IntSupplier markY = () -> 0;

        Ticket() { setOpaque(false); }

        void setMarkY(java.util.function.IntSupplier y) { markY = y; }

        private Area shape(int w, int h) {
            Area a = new Area(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 22, 22));
            int y = markY.getAsInt();
            a.subtract(new Area(new Ellipse2D.Float(-NOTCH, y - NOTCH, 2 * NOTCH, 2 * NOTCH)));
            a.subtract(new Area(new Ellipse2D.Float(w - 1 - NOTCH, y - NOTCH, 2 * NOTCH, 2 * NOTCH)));
            return a;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            Area body = shape(w, h);
            g2.setColor(Theme.CREAM);                                  // a soft tint on the white card: the notches show
            g2.fill(body);
            g2.setColor(Theme.BORDER);
            g2.draw(body);
            int y = markY.getAsInt();
            g2.setColor(Theme.FIELD_BORDER);
            g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{6f, 6f}, 0f));
            g2.drawLine(NOTCH + 8, y, w - NOTCH - 8, y);
            g2.dispose();
        }
    }

    /** The green check in its circle: it grows in with a small bounce (still when motion is reduced). */
    private static final class Check extends JComponent {
        private double k = 1;
        private final Motion.Spring pop = new Motion.Spring(0, 0.55, 0.45, 0.002, v -> {
            k = v;
            repaint();
        });

        Check() {
            setPreferredSize(new Dimension(80, 80));
            setMaximumSize(new Dimension(80, 80));
        }

        void play() {
            if (Motion.reduced()) return;
            k = 0;
            pop.animateTo(1);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double s = Math.max(0, k);
            g2.translate(40, 40);
            g2.scale(s, s);
            g2.setColor(Theme.SUCCESS_BG);
            g2.fill(new Ellipse2D.Double(-40, -40, 80, 80));
            g2.setColor(Theme.SUCCESS);
            g2.fill(new Ellipse2D.Double(-28, -28, 56, 56));
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(-12, 1, -3, 10);
            g2.drawLine(-3, 10, 13, -8);
            g2.dispose();
        }
    }

    // ---------- small helpers ----------
    private static JButton withIcon(JButton b, String key) {
        NavIcon i = new NavIcon(key, 18);
        i.setColor(Theme.PRIMARY_TEXT);
        b.setIcon(i);
        b.setIconTextGap(8);
        return b;
    }

    private static JComponent sized(JComponent c, int h) {
        c.setPreferredSize(new Dimension(WIDTH, h));
        c.setMaximumSize(new Dimension(WIDTH, h));
        return c;
    }

    private static JComponent center(JComponent c) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.CENTER_ALIGNMENT);
        row.add(c);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return row;
    }

    private static <T> T find(Component c, Class<T> type) {
        if (c == null) return null;
        if (type.isInstance(c)) return type.cast(c);
        if (c instanceof Container k) {
            for (Component child : k.getComponents()) {
                T t = find(child, type);
                if (t != null) return t;
            }
        }
        return null;
    }

    private static JPanel column() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}
