package ui.common;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.SwingUtilities;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.MouseWheelEvent;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Rectangle;

/** Wraps a screen in a vertical scroll area: it scrolls only when the window is too small. */
public class ScrollPage extends JScrollPane {

    public ScrollPage(JComponent screen) {
        super(new Body(screen), VERTICAL_SCROLLBAR_AS_NEEDED, HORIZONTAL_SCROLLBAR_NEVER);
        setBorder(null);
        setOpaque(false);
        getViewport().setOpaque(false);
        // Repaint the whole visible area when scrolling: the default "blit" mode leaves ghost
        // pieces of cards (and over the footer) because our cards have rounded, transparent corners.
        getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        getVerticalScrollBar().setUnitIncrement(18);
        forwardNestedWheel(screen);
        getVerticalScrollBar().addAdjustmentListener(e -> repaint(0, 0, getWidth(), EDGE + 2));
    }

    private static final int EDGE = 12;

    /**
     * Scroll edge effect (Apple): instead of a fixed line under the top bar, a soft shade appears at the top
     * of the page as soon as content has scrolled under the bar, and goes away at the top of the page.
     */
    @Override public void paint(java.awt.Graphics g) {
        super.paint(g);
        int scrolled = getVerticalScrollBar().getValue();
        if (scrolled <= 0) return;
        java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
        float strength = Math.min(1f, scrolled / 24f) * (Theme.isDark() ? 0.45f : 0.12f);   // grows in over the first pixels
        g2.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(0, 0, 0, Math.round(strength * 255)),
                0, EDGE, new java.awt.Color(0, 0, 0, 0)));
        g2.fillRect(0, 0, getViewport().getWidth(), EDGE);
        g2.dispose();
    }

    /**
     * A scroll area inside the page (a table card, a text box) keeps the mouse wheel for itself even when
     * it has nothing left to scroll, so the page seems frozen under the pointer. Each nested scroll area
     * now scrolls only while it can, and otherwise hands the wheel to the page.
     */
    private void forwardNestedWheel(java.awt.Container c) {
        for (Component k : c.getComponents()) {
            if (k instanceof JScrollPane inner && inner != this) {
                inner.setWheelScrollingEnabled(false);
                inner.addMouseWheelListener(e -> {
                    JScrollBar bar = inner.getVerticalScrollBar();
                    boolean down = e.getPreciseWheelRotation() > 0;
                    boolean canScroll = bar.isVisible() && (down
                            ? bar.getValue() + bar.getVisibleAmount() < bar.getMaximum()
                            : bar.getValue() > bar.getMinimum());
                    if (canScroll) {
                        int step = (int) Math.round(e.getPreciseWheelRotation() * Math.max(1, bar.getUnitIncrement(1)));
                        bar.setValue(bar.getValue() + (step == 0 ? (down ? 1 : -1) : step));
                    } else {
                        MouseWheelEvent forwarded = (MouseWheelEvent) SwingUtilities.convertMouseEvent(inner, e, this);
                        this.dispatchEvent(forwarded);
                    }
                    e.consume();
                });
            }
            if (k instanceof java.awt.Container cc) forwardNestedWheel(cc);
        }
    }

    private static final class Body extends JPanel implements Scrollable {
        Body(JComponent inner) {
            setOpaque(false);
            setLayout(new BorderLayout());
            add(inner, BorderLayout.CENTER);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }

        @Override public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) { return 18; }

        @Override public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
            return orientation == javax.swing.SwingConstants.VERTICAL ? r.height - 40 : r.width - 40;
        }

        @Override public boolean getScrollableTracksViewportWidth() { return true; }

        @Override public boolean getScrollableTracksViewportHeight() {
            Container p = getParent();
            return p instanceof JViewport vp && vp.getHeight() >= getPreferredSize().height;
        }
    }
}