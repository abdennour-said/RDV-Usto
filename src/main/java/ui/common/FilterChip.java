package ui.common;

import javax.swing.JComponent;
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

/** Clickable pill used for status filters: peach when idle, dark brown when selected. */
public class FilterChip extends JComponent {
    private String text;
    private boolean selected;

    public FilterChip(String text, Runnable click) {
        this.text = text;
        setFont(Theme.font(Font.BOLD, 12));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { click.run(); }
        });
        A11y.keyboardClick(this, click);                 // Tab, then Entrée or Espace
    }

    /** A screen reader hears the text, "bouton radio" and whether it is chosen. */
    @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override public String getAccessibleName() { return text; }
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


    public void setText(String t) {
        text = t;
        revalidate();
        repaint();
    }

    public void setSelected(boolean s) {
        selected = s;
        repaint();
    }

    @Override public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        return new Dimension(fm.stringWidth(text) + 22, 28);
    }

    @Override public Dimension getMaximumSize() { return getPreferredSize(); }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        g2.setColor(selected ? Theme.PRIMARY : Theme.PEACH);
        g2.fillRoundRect(0, 0, w, h, h, h);
        g2.setColor(selected ? Color.WHITE : Theme.DARK);
        g2.setFont(getFont());
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(text, (w - fm.stringWidth(text)) / 2, Theme.baseline(fm, h));
        A11y.focusRing(g2, this, h);
        g2.dispose();
    }
}
