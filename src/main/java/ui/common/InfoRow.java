package ui.common;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;

/** One line of a detail page: a small label on the left, the value on the right, a thin line below. */
public class InfoRow extends JPanel {
    private static final int LABEL_WIDTH = 280;

    public InfoRow(String label, JComponent value) {
        super(new BorderLayout(24, 0));
        setOpaque(false);
        setAlignmentX(Component.LEFT_ALIGNMENT);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(16, 0, 16, 0)));
        JLabel l = new JLabel(label);
        l.setFont(Theme.font(Font.PLAIN, 14));
        l.setForeground(Theme.DARK);
        l.setVerticalAlignment(JLabel.TOP);
        l.setPreferredSize(new Dimension(LABEL_WIDTH, 24));
        add(l, BorderLayout.LINE_START);
        add(value, BorderLayout.CENTER);
    }

    /** A row whose value is plain text. */
    public static InfoRow text(String label, String value) {
        JLabel v = new JLabel(value == null || value.isBlank() ? "—" : value);
        v.setFont(Theme.font(Font.PLAIN, 17));
        v.setForeground(Theme.DARK);
        return new InfoRow(label, v);
    }

    /** A row whose value is a small component (a chip) kept at its own size. */
    public static InfoRow chip(String label, JComponent chip) {
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        holder.setOpaque(false);
        holder.add(chip);
        return new InfoRow(label, holder);
    }

    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    @Override public Dimension getMinimumSize() { return new Dimension(0, getPreferredSize().height); }
}