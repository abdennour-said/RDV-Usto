package ui.common;

import model.Notification;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JSeparator;
import javax.swing.SwingConstants;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.Path2D;
import java.util.List;

/**
 * Bell in the top bar. A red badge shows the unread count; pressing the bell opens a panel with the
 * 6 newest notifications, "Tout marquer comme lu" and "Voir toutes les notifications".
 */
public class NotificationBell extends JButton {
    private static final Color BADGE = Theme.ERROR;
    private static final int PANEL_WIDTH = 380;
    private static final int LATEST = 6;

    private final NotificationCenter center;
    private int count;

    public NotificationBell(NotificationCenter center) {
        this.center = center;
        setPreferredSize(new Dimension(44, 44));
        setMinimumSize(new Dimension(44, 44));          // GridBagLayout falls back to the minimum when space is short: keep it whole
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        getModel().addChangeListener(e -> repaint());
        addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { repaint(); }
            @Override public void focusLost(FocusEvent e) { repaint(); }
        });
        center.addListener(n -> {
            count = n;
            String text = n == 0 ? I18n.t("Notifications, aucune non lue") : I18n.t("Notifications, ") + n + I18n.t(" non lue") + (n > 1 ? "s" : "");
            setToolTipText(text);
            getAccessibleContext().setAccessibleName(text);
            repaint();
        });
        addActionListener(e -> showPanel());
    }

    // ---------- the drop-down panel ----------
    private void showPanel() {
        JPopupMenu popup = new JPopupMenu();
        popup.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        popup.setBackground(Theme.SURFACE);

        JPanel panel = new JPanel();
        panel.setLayout(new RtlBoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(BorderFactory.createEmptyBorder(14, 10, 10, 10));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.setBorder(BorderFactory.createEmptyBorder(0, 6, 8, 4));
        JLabel title = new JLabel(I18n.t("Notifications"));
        title.setFont(Theme.font(Font.BOLD, 16));
        title.setForeground(Theme.DARK);
        head.add(title, BorderLayout.LINE_START);
        JButton markAll = link(I18n.t("Tout marquer comme lu"));
        markAll.setEnabled(count > 0);
        markAll.addActionListener(e -> {
            popup.setVisible(false);
            center.markAllRead(null);
        });
        head.add(markAll, BorderLayout.LINE_END);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
        panel.add(head);

        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new RtlBoxLayout(list, BoxLayout.Y_AXIS));
        list.setAlignmentX(Component.LEFT_ALIGNMENT);
        list.add(note(I18n.t("Chargement…")));
        panel.add(list);

        panel.add(Box.createVerticalStrut(6));
        JSeparator line = new JSeparator();
        line.setForeground(Theme.BORDER);
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        panel.add(line);
        panel.add(Box.createVerticalStrut(6));
        JButton all = link(I18n.t("Voir toutes les notifications"));
        all.setHorizontalAlignment(SwingConstants.CENTER);
        all.setAlignmentX(Component.LEFT_ALIGNMENT);
        all.setMaximumSize(new Dimension(Integer.MAX_VALUE, all.getPreferredSize().height));
        all.addActionListener(e -> {
            popup.setVisible(false);
            center.showAll();
        });
        panel.add(all);

        panel.setPreferredSize(new Dimension(PANEL_WIDTH, panel.getPreferredSize().height));
        popup.add(panel);
        popup.show(this, getWidth() - PANEL_WIDTH, getHeight() + 6);

        center.load(false, LATEST, items -> {
            list.removeAll();
            if (items.isEmpty()) {
                list.add(note(I18n.t("Aucune notification pour le moment.")));
            }
            for (Notification n : items) {
                list.add(new NotificationRow(n, PANEL_WIDTH - 120, () -> {
                    popup.setVisible(false);
                    center.open(n);
                }));
            }
            panel.setPreferredSize(null);
            panel.setPreferredSize(new Dimension(PANEL_WIDTH, panel.getPreferredSize().height));
            popup.pack();
            if (!items.isEmpty()) list.getComponent(0).requestFocusInWindow();
        }, () -> {
            list.removeAll();
            list.add(note(I18n.t("Impossible de charger les notifications.")));
            popup.pack();
        });
    }

    private static JLabel note(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(Font.PLAIN, 13));
        l.setForeground(Theme.MUTED);
        l.setBorder(BorderFactory.createEmptyBorder(12, 6, 12, 6));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** A text button drawn like a link (brown, underlined while hovered or focused). */
    static JButton link(String text) {
        JButton b = new JButton(text);
        b.setFont(Theme.font(Font.BOLD, 12));
        b.setForeground(Theme.ACCENT);
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        Runnable underline = () -> b.setText(b.isEnabled() && (b.isFocusOwner() || b.getModel().isRollover())
                ? "<html><u>" + text + "</u></html>" : text);
        b.getModel().addChangeListener(e -> underline.run());
        b.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { underline.run(); }
            @Override public void focusLost(FocusEvent e) { underline.run(); }
        });
        b.getAccessibleContext().setAccessibleName(text);
        return b;
    }

    // ---------- the bell itself ----------
    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        if (getModel().isRollover() || getModel().isPressed() || isFocusOwner()) {
            g2.setColor(getModel().isPressed() ? Theme.PEACH : Theme.HOVER);
            g2.fillOval(0, 0, w - 1, h - 1);
        }
        if (isFocusOwner()) {
            g2.setColor(Theme.ACCENT);
            g2.setStroke(new BasicStroke(2f));
            g2.drawOval(1, 1, w - 3, h - 3);
        }

        // bell: dome + rim + clapper, centred
        double cx = w / 2.0, cy = h / 2.0;
        Path2D bell = new Path2D.Double();
        bell.moveTo(cx - 8, cy + 5);
        bell.lineTo(cx - 8, cy - 1);
        bell.curveTo(cx - 8, cy - 7, cx - 4, cy - 10, cx, cy - 10);
        bell.curveTo(cx + 4, cy - 10, cx + 8, cy - 7, cx + 8, cy - 1);
        bell.lineTo(cx + 8, cy + 5);
        bell.lineTo(cx + 10, cy + 7);
        bell.lineTo(cx - 10, cy + 7);
        bell.closePath();
        g2.setColor(Theme.PRIMARY);
        g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(bell);
        g2.drawArc((int) cx - 3, (int) cy + 7, 6, 5, 180, 180);

        if (count > 0) {
            String text = count > 9 ? "9+" : String.valueOf(count);
            g2.setFont(Theme.font(Font.BOLD, 10));
            FontMetrics fm = g2.getFontMetrics();
            int bw = Math.max(18, fm.stringWidth(text) + 8), bh = 18;
            int bx = w - bw - 2, by = 2;
            g2.setColor(Theme.SURFACE);
            g2.fillRoundRect(bx - 2, by - 2, bw + 4, bh + 4, bh + 4, bh + 4);
            g2.setColor(BADGE);
            g2.fillRoundRect(bx, by, bw, bh, bh, bh);
            g2.setColor(Theme.isDark() ? Theme.SURFACE : Color.WHITE);   // dark number on the lighter red of dark mode
            g2.drawString(text, bx + (bw - fm.stringWidth(text)) / 2, by + Theme.baseline(fm, bh));
        }
        g2.dispose();
    }
}
