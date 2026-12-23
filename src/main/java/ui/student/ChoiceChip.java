package ui.student;

import ui.common.Feedback;
import ui.common.A11y;
import ui.common.I18n;
import ui.common.Theme;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

public class ChoiceChip extends JComponent {
    private final String[] lines;
    private final int[] sizes;
    private boolean selected, hover;
    private int arc = 14;
    private final Feedback.Press press = new Feedback.Press(this, 0.95);

    @Override public void paint(Graphics g) {
        Graphics2D g2 = press.scaled(g);
        super.paint(g2);
        g2.dispose();
    }

    public static ChoiceChip date(LocalDate d, Runnable onClick) {
        String dow = d.getDayOfWeek().getDisplayName(TextStyle.SHORT, I18n.locale()).toUpperCase(I18n.locale());
        String mon = d.getMonth().getDisplayName(TextStyle.SHORT, I18n.locale()).toUpperCase(I18n.locale());
        return new ChoiceChip(new String[]{dow, String.valueOf(d.getDayOfMonth()), mon},
                new int[]{11, 26, 11}, 88, onClick);
    }

    public static ChoiceChip time(LocalTime t, Runnable onClick) {
        ChoiceChip c = new ChoiceChip(new String[]{t.format(DateTimeFormatter.ofPattern("HH:mm"))},
                new int[]{15}, 42, onClick);
        c.arc = 42;                                          // a pill
        return c;
    }

    private ChoiceChip(String[] lines, int[] sizes, int height, Runnable onClick) {
        this.lines = lines;
        this.sizes = sizes;
        setPreferredSize(new Dimension(100, height));
        setMinimumSize(new Dimension(60, height));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
            @Override public void mouseExited(MouseEvent e)  { hover = false; repaint(); }
            @Override public void mousePressed(MouseEvent e) { onClick.run(); }
        });
        addMouseListener(press.listener());    // sinks a little while pressed
        A11y.keyboardClick(this, onClick);     // Tab, then Entrée or Espace
    }

    /** A screen reader hears the text, "bouton radio" and whether it is chosen. */
    @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override public String getAccessibleName() { return String.join(" ", lines); }
                @Override public javax.accessibility.AccessibleRole getAccessibleRole() { return javax.accessibility.AccessibleRole.RADIO_BUTTON; }
                @Override public javax.accessibility.AccessibleStateSet getAccessibleStateSet() {
                    javax.accessibility.AccessibleStateSet set = super.getAccessibleStateSet();
                    if (selected) set.add(javax.accessibility.AccessibleState.CHECKED);
                    return set;
                }
            };
        }
        return accessibleContext;
    }


    public void setSelected(boolean selected) {
        this.selected = selected;
        repaint();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        float w = getWidth() - 1, h = getHeight() - 1;

        g2.setColor(selected ? Theme.PRIMARY : (hover ? Theme.PEACH : Theme.SURFACE));
        g2.fill(new RoundRectangle2D.Float(0, 0, w, h, arc, arc));
        g2.setColor(selected ? Theme.PRIMARY : (hover ? Theme.PRIMARY : Theme.BORDER));
        g2.setStroke(new BasicStroke(hover && !selected ? 1.5f : 1f));
        g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, arc, arc));

        FontMetrics[] fms = new FontMetrics[lines.length];
        int total = 0;
        for (int i = 0; i < lines.length; i++) {
            fms[i] = g2.getFontMetrics(Theme.font(Font.BOLD, sizes[i]));
            total += fms[i].getHeight();
        }
        int y = (getHeight() - total) / 2;
        for (int i = 0; i < lines.length; i++) {
            g2.setFont(Theme.font(Font.BOLD, sizes[i]));
            boolean main = lines.length == 1 || i == 1;
            g2.setColor(selected ? Color.WHITE : (main ? Theme.DARK : Theme.MUTED));
            int x = (getWidth() - fms[i].stringWidth(lines[i])) / 2;
            g2.drawString(lines[i], x, y + fms[i].getAscent());
            y += fms[i].getHeight();
        }
        A11y.focusRing(g2, this, arc);
        g2.dispose();
    }
}