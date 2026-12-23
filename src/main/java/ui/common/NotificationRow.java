package ui.common;

import model.Notification;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

/**
 * One notification as a real button (Tab, Space/Enter, read by screen readers):
 * a small icon for its kind, the message (bold while unread), how long ago, and a dot while unread.
 * An announcement also shows its text: in full on the Notifications page, shortened in the bell's panel.
 */
public class NotificationRow extends JButton {
    private static final Color UNREAD_BG = Theme.HIGHLIGHT;
    private final boolean unread;

    /** @param textWidth width in pixels at which the message wraps */
    public NotificationRow(Notification n, int textWidth, Runnable onOpen) {
        this(n, textWidth, false, onOpen);
    }

    /** @param fullText true shows an announcement's whole text (Notifications page), false a short preview */
    public NotificationRow(Notification n, int textWidth, boolean fullText, Runnable onOpen) {
        this.unread = !n.read();
        setLayout(new BorderLayout(12, 0));
        setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setAlignmentX(Component.LEFT_ALIGNMENT);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        add(new KindIcon(n.kind(), n.important()), BorderLayout.LINE_START);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new RtlBoxLayout(texts, BoxLayout.Y_AXIS));
        // Swing's HTML reads a CSS width as points (1/72 in), drawn a third larger on screen: convert pixels to points
        JLabel message = new JLabel("<html><div" + I18n.htmlAlign() + " style='width:" + (textWidth * 3 / 4) + "px'>" + escape(NotificationText.translate(n.message())) + "</div></html>");
        message.setFont(Theme.font(unread ? Font.BOLD : Font.PLAIN, 13));
        message.setForeground(Theme.DARK);
        JLabel when = new JLabel((n.important() ? I18n.t("Importante · ") : "") + NotificationCenter.when(n.createdAt()));
        when.setFont(Theme.font(n.important() ? Font.BOLD : Font.PLAIN, 11));
        when.setForeground(n.important() ? Theme.ERROR : unread ? Theme.ACCENT : Theme.MUTED);
        texts.add(message);
        if (n.detail() != null && !n.detail().isBlank()) {
            String body = NotificationText.translateDetail(n.detail().strip());
            if (!fullText && body.length() > 110) body = body.substring(0, 107).strip() + "…";
            JLabel detail = new JLabel("<html><div" + I18n.htmlAlign() + " style='width:" + (textWidth * 3 / 4) + "px'>"
                    + escape(body).replace("\n", "<br>") + "</div></html>");
            detail.setFont(Theme.font(Font.PLAIN, 13));
            detail.setForeground(Theme.MUTED);
            texts.add(Box.createVerticalStrut(4));
            texts.add(detail);
        }
        texts.add(Box.createVerticalStrut(4));
        texts.add(when);
        add(texts, BorderLayout.CENTER);

        JComponent dot = new JComponent() {
            { setPreferredSize(new Dimension(10, 10)); }
            @Override protected void paintComponent(Graphics g) {
                if (!unread) return;
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.ACCENT);
                g2.fillOval(1, 6, 8, 8);
                g2.dispose();
            }
        };
        add(dot, BorderLayout.LINE_END);

        getAccessibleContext().setAccessibleName((unread ? I18n.t("Non lue : ") : "") + NotificationText.translate(n.message())
                + (n.detail() != null ? ". " + NotificationText.translateDetail(n.detail()) : "") + ", " + when.getText());
        getModel().addChangeListener(e -> repaint());
        addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { repaint(); }
            @Override public void focusLost(FocusEvent e) { repaint(); }
        });
        addActionListener(e -> onOpen.run());
    }

    // a JButton normally sizes itself from its text; this one follows the components inside
    @Override public Dimension getPreferredSize() { return getLayout().preferredLayoutSize(this); }
    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    @Override public Dimension getMinimumSize() { return getLayout().minimumLayoutSize(this); }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        Color bg = getModel().isPressed() ? Theme.PEACH
                : getModel().isRollover() ? Theme.HOVER
                : unread ? UNREAD_BG : null;
        if (bg != null) {
            g2.setColor(bg);
            g2.fillRoundRect(2, 2, w - 4, h - 4, 10, 10);
        }
        if (isFocusOwner()) {
            g2.setColor(Theme.ACCENT);
            g2.setStroke(new BasicStroke(2f));
            g2.drawRoundRect(2, 2, w - 5, h - 5, 10, 10);
        }
        g2.dispose();
    }

    /** Messages may quote what a student typed: never let it be read as HTML. */
    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** A 32 px round icon: calendar = appointment, speech bubble = request, person = account, megaphone = announcement. */
    static class KindIcon extends JComponent {
        private final String kind;
        private final boolean important;

        KindIcon(String kind, boolean important) {
            this.kind = kind;
            this.important = important;
            setPreferredSize(new Dimension(32, 32));
            setAlignmentY(Component.TOP_ALIGNMENT);
        }

        @Override public Dimension getMaximumSize() { return getPreferredSize(); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color tint = important ? Theme.ERROR : switch (kind) {
                case Notification.REQUEST -> Theme.SUCCESS;
                case Notification.ANNOUNCEMENT -> Theme.PRIMARY_TEXT;
                case Notification.ACCOUNT -> Theme.PRIMARY_TEXT;
                case Notification.REMINDER -> Theme.WARNING;
                case Notification.SUPPORT -> Theme.SUCCESS;
                default -> Theme.ACCENT;
            };
            g2.setColor(new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), 30));
            g2.fillOval(0, 0, 32, 32);
            g2.setColor(tint);
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (kind) {
                case Notification.REQUEST -> {                 // speech bubble
                    g2.drawRoundRect(9, 10, 14, 10, 4, 4);
                    g2.drawLine(12, 20, 11, 24);
                    g2.drawLine(11, 24, 15, 20);
                }
                case Notification.ANNOUNCEMENT -> {            // megaphone
                    java.awt.geom.Path2D horn = new java.awt.geom.Path2D.Float();
                    horn.moveTo(9, 14);
                    horn.lineTo(13, 14);
                    horn.lineTo(21, 10);
                    horn.lineTo(21, 22);
                    horn.lineTo(13, 18);
                    horn.lineTo(9, 18);
                    horn.closePath();
                    g2.draw(horn);
                    g2.drawLine(12, 18, 13, 23);
                }
                case Notification.REMINDER -> {                // alarm clock
                    g2.drawOval(9, 10, 14, 14);
                    g2.drawLine(16, 17, 16, 13);
                    g2.drawLine(16, 17, 19, 18);
                    g2.drawArc(7, 7, 6, 6, 45, 135);
                    g2.drawArc(19, 7, 6, 6, 0, 135);
                    g2.drawLine(11, 24, 10, 26);
                    g2.drawLine(21, 24, 22, 26);
                }
                case Notification.SUPPORT -> {                 // headset
                    g2.drawArc(9, 9, 14, 14, 0, 180);
                    g2.fillRoundRect(8, 15, 4, 6, 2, 2);
                    g2.fillRoundRect(20, 15, 4, 6, 2, 2);
                    g2.drawArc(14, 17, 8, 8, 270, 90);
                    g2.drawLine(18, 25, 15, 25);
                }
                case Notification.ACCOUNT -> {                 // person
                    g2.drawOval(12, 8, 8, 8);
                    g2.drawArc(9, 17, 14, 12, 0, 180);
                }
                default -> {                                   // calendar
                    g2.drawRoundRect(9, 10, 14, 13, 3, 3);
                    g2.drawLine(9, 14, 23, 14);
                    g2.drawLine(13, 8, 13, 11);
                    g2.drawLine(19, 8, 19, 11);
                }
            }
            g2.dispose();
        }
    }
}
