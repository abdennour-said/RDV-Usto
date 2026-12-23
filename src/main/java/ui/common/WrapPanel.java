package ui.common;

import javax.swing.JPanel;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;

/**
 * A row of small items (chips, labels) that goes on to a new line when it is full. A plain FlowLayout
 * also wraps, but it asks for the height of one line only, so in a column the second line is cut off.
 */
public class WrapPanel extends JPanel {
    public WrapPanel(int hgap, int vgap) {
        super(new FlowLayout(FlowLayout.LEADING, hgap, vgap));
        setOpaque(false);
    }

    @Override public Dimension getPreferredSize() { return wrapped(); }
    @Override public Dimension getMinimumSize() { return new Dimension(0, wrapped().height); }
    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, wrapped().height); }

    /** The height of the lines needed at the width the panel has (or its parent offers). */
    private Dimension wrapped() {
        Container parent = getParent();
        return wrapped(getWidth() > 0 ? getWidth() : parent != null && parent.getWidth() > 0 ? parent.getWidth() : Integer.MAX_VALUE);
    }

    /** The size the lines need if the panel is {@code width} wide (a parent can ask before laying it out). */
    public Dimension wrapped(int width) {
        FlowLayout fl = (FlowLayout) getLayout();
        Insets in = getInsets();
        int room = width - in.left - in.right - fl.getHgap() * 2;
        int lineW = 0, lineH = 0, height = 0, widest = 0;
        for (Component c : getComponents()) {
            if (!c.isVisible()) continue;
            Dimension d = c.getPreferredSize();
            if (lineW > 0 && lineW + fl.getHgap() + d.width > room) {
                height += lineH + fl.getVgap();
                widest = Math.max(widest, lineW);
                lineW = 0;
                lineH = 0;
            }
            lineW += (lineW > 0 ? fl.getHgap() : 0) + d.width;
            lineH = Math.max(lineH, d.height);
        }
        height += lineH + fl.getVgap() * 2;
        widest = Math.max(widest, lineW);
        return new Dimension(Math.min(width, widest + in.left + in.right + fl.getHgap() * 2), height + in.top + in.bottom);
    }

    @Override public void setBounds(int x, int y, int w, int h) {
        boolean changed = w != getWidth();
        super.setBounds(x, y, w, h);
        if (changed) javax.swing.SwingUtilities.invokeLater(() -> { revalidate(); repaint(); });   // new width: new number of lines
    }
}
