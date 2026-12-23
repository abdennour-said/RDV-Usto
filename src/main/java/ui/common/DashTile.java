package ui.common;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * One number of a dashboard: a coloured icon, the label, the big value and a short line under it.
 * The whole tile opens its page (click, Enter or Space), with the 0.97 press of the rest of the app.
 */
public final class DashTile extends RoundedPanel {
    private final Feedback.Press press = new Feedback.Press(this, 0.97);
    private final String name;
    private boolean selected;                 // a tile used as a filter: the one that is on
    private final JLabel value = ApptParts.label("—", Theme.font(Font.BOLD, 30), Theme.DARK);
    private final JLabel sub = ApptParts.label(" ", Theme.font(Font.PLAIN, 12), Theme.MUTED);

    /** @param glyph one of {@link ApptParts.Glyph}'s kinds; {@code open} may be null (not clickable) */
    public DashTile(int glyph, Color color, String name, Runnable open) {
        super(18, Theme.SURFACE, Theme.BORDER);
        this.name = name;
        setLayout(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        JPanel top = new JPanel(new BorderLayout(10, 0));
        top.setOpaque(false);
        ApptParts.Glyph icon = new ApptParts.Glyph(glyph);
        icon.color = color;
        JLabel badge = new JLabel(icon) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), Theme.isDark() ? 60 : 30));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setHorizontalAlignment(JLabel.CENTER);
        badge.setPreferredSize(new Dimension(34, 34));
        top.add(badge, BorderLayout.LINE_START);
        top.add(ApptParts.label(name, Theme.font(Font.BOLD, 13), Theme.MUTED), BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
        words.add(value);
        words.add(Box.createVerticalStrut(2));
        words.add(sub);
        add(words, BorderLayout.CENTER);
        if (open != null) {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFocusable(true);
            addMouseListener(press.listener());
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { setBorderColor(Theme.ACCENT); }
                @Override public void mouseExited(MouseEvent e) { setBorderColor(selected ? Theme.PRIMARY : Theme.BORDER); }
                @Override public void mouseClicked(MouseEvent e) { open.run(); }
            });
            A11y.keyboardClick(this, open);
        }
        set("—", " ");
    }

    /** New value and line; the spoken name follows. */
    public DashTile set(String v, String line) {
        value.setText(v);
        sub.setText(line == null || line.isEmpty() ? " " : line);
        getAccessibleContext().setAccessibleName(name + " : " + v + (line == null ? "" : ", " + line));
        return this;
    }

    /** Marks the tile as the active filter (blue border, soft blue fill). */
    public void setSelected(boolean on) {
        selected = on;
        setBorderColor(on ? Theme.PRIMARY : Theme.BORDER);
        setFill(on ? Theme.PEACH : Theme.SURFACE);
        getAccessibleContext().setAccessibleDescription(on ? I18n.t("Filtre actif") : null);
    }

    @Override public void paint(Graphics g) {
        Graphics2D g2 = press.scaled(g);
        super.paint(g2);
        g2.dispose();
    }

}
