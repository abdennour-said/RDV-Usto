package ui.common;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;

/**
 * The selection strip of a table with check boxes, shown INSIDE the table's card, at its bottom:
 * hidden while nothing is ticked, then "3 rendez-vous sélectionnés" with the screen's buttons. Being
 * at the bottom, it never pushes the rows down under the pointer when it appears.
 *
 * The screen keeps its own buttons (their texts, listeners and enabled state); this class only lays
 * them out. Put it in the card with {@link #attachTo}.
 */
public class SelectionBar extends FitPanel {
    private final JLabel count = new JLabel(" ");
    private WrapPanel row;

    /** @param hint what the check boxes are for (read by screen readers); @param actions the buttons, in order */
    public SelectionBar(String hint, JButton... actions) {
        super(new BorderLayout());
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        getAccessibleContext().setAccessibleDescription(hint);

        RoundedPanel strip = new RoundedPanel(12, Theme.PEACH, Theme.WARM_BORDER);
        strip.setLayout(new BorderLayout());
        strip.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        // one wrapping row: the count, then the buttons; when the card is narrow the buttons go on a
        // second line instead of sliding under the count
        row = new WrapPanel(6, 4);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        left.setOpaque(false);
        left.add(new Tick(Tick.ON, false, false));
        count.setFont(Theme.font(Font.BOLD, 14));
        count.setForeground(Theme.PRIMARY_TEXT);
        left.add(count);
        left.setPreferredSize(new Dimension(left.getPreferredSize().width, 36));
        row.add(left);
        for (JButton b : actions) {
            b.putClientProperty("JComponent.minimumWidth", 0);      // compact: as wide as its text
            b.setMargin(new java.awt.Insets(4, 12, 4, 12));
            b.setPreferredSize(null);
            b.setPreferredSize(new Dimension(b.getPreferredSize().width + 8, 36));
            row.add(b);
        }
        strip.add(row, BorderLayout.CENTER);
        row.addComponentListener(new java.awt.event.ComponentAdapter() {   // wrapped onto 2 lines: grow
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                if (row.getPreferredSize().height != row.getHeight()) SelectionBar.this.revalidate();
            }
        });
        add(strip, BorderLayout.CENTER);
        setVisible(false);
    }

    /** Its height comes from the width it really has: buttons on a second line are never cut off. */
    @Override public Dimension getPreferredSize() {
        Dimension d = super.getPreferredSize();
        java.awt.Container card = getParent();
        int w = getWidth() > 0 ? getWidth() : card != null ? card.getWidth() - card.getInsets().left - card.getInsets().right : 0;
        if (w <= 0 || row == null) return d;
        java.awt.Container strip = row.getParent();
        java.awt.Insets a = getInsets(), b = strip.getInsets();
        int h = row.wrapped(w - a.left - a.right - b.left - b.right).height;
        return new Dimension(d.width, h + a.top + a.bottom + b.top + b.bottom);
    }

    /** Puts the strip at the bottom of the table's card. */
    public void attachTo(JPanel card) {
        card.add(this, BorderLayout.SOUTH);
    }

    /** Hides the strip (n = 0) or shows it with {@code countText}. */
    public void update(int n, String countText) {
        count.setText(countText);
        java.awt.Container line = count.getParent();
        if (line instanceof JPanel l) {                  // the count's box follows its text
            l.setPreferredSize(null);
            l.setPreferredSize(new Dimension(l.getPreferredSize().width, 36));
        }
        revalidate();
        if (isVisible() != n > 0) {
            setVisible(n > 0);
            java.awt.Container card = getParent();
            if (card != null) {
                card.revalidate();
                card.repaint();
            }
        }
    }

    /** A button whose text grows ("Accepter (12)") is re-measured so it is never cut. */
    public static void resize(JButton b) {
        b.setPreferredSize(null);
        b.setPreferredSize(new Dimension(b.getPreferredSize().width + 8, 36));
    }
}
