package ui.common;

import javax.swing.JTextArea;
import javax.swing.text.View;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

/**
 * Read-only text that wraps to whatever width its container gives it: its height follows the width,
 * so it never overflows a narrow card or leaves a wide one half empty (Arabic: right to left).
 */
public class WrapText extends JTextArea {
    private final int fallback;
    private int lastHeight = -1;

    public WrapText(String text, Font f, Color c, int fallbackWidth) {
        super(text);
        this.fallback = fallbackWidth;
        setFont(f);
        setForeground(c);
        setOpaque(false);
        setEditable(false);
        setFocusable(false);
        setLineWrap(true);
        setWrapStyleWord(true);
        setBorder(null);
        setHighlighter(null);
        setComponentOrientation(I18n.orientation());
        setAlignmentX(Component.LEFT_ALIGNMENT);
        addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) {
                int h = heightFor(getWidth());
                if (h != lastHeight) {          // the lines changed: ask the parents for the new height
                    lastHeight = h;
                    revalidate();
                }
            }
        });
    }

    private int heightFor(int width) {
        Insets in = getInsets();
        View root = getUI().getRootView(this);
        root.setSize(Math.max(1, width - in.left - in.right), Integer.MAX_VALUE);
        return (int) Math.ceil(root.getPreferredSpan(View.Y_AXIS)) + in.top + in.bottom;
    }

    @Override public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : fallback;
        return new Dimension(Math.min(w, fallback), heightFor(w));
    }

    @Override public Dimension getMinimumSize() { return new Dimension(40, getPreferredSize().height); }

    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
}
