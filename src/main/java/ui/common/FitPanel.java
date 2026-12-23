package ui.common;

import javax.swing.JPanel;
import java.awt.Dimension;
import java.awt.LayoutManager;

/**
 * A transparent panel whose height always follows its content: never squeezed, never stretched.
 * Use it inside a vertical BoxLayout for rows whose content can grow (cards, bulk bars, day columns).
 */
public class FitPanel extends JPanel {
    public FitPanel(LayoutManager layout) {
        super(layout);
        setOpaque(false);
    }

    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    @Override public Dimension getMinimumSize() { return new Dimension(0, getPreferredSize().height); }
}
