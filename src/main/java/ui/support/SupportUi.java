package ui.support;

import model.TicketStatus;
import ui.common.I18n;
import ui.common.StatusChip;
import ui.common.Theme;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.TableCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.format.DateTimeFormatter;

/** Small pieces shared by the support screens and the student's "Support" page. */
public final class SupportUi {
    private SupportUi() {}

    static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public static Color background(TicketStatus s) {
        return switch (s) {
            case NEW -> Theme.WARNING_BG;
            case IN_PROGRESS -> Theme.SOFT;
            case WAITING -> Theme.NEUTRAL_BG;
            case RESOLVED -> Theme.SUCCESS_BG;
        };
    }

    public static Color foreground(TicketStatus s) {
        return switch (s) {
            case NEW -> Theme.WARNING;
            case IN_PROGRESS -> Theme.PRIMARY_TEXT;
            case WAITING -> Theme.MUTED;
            case RESOLVED -> Theme.SUCCESS;
        };
    }

    public static StatusChip chip(TicketStatus s) { return new StatusChip(s.label(), background(s), foreground(s)); }

    /** A TicketStatus in a table cell, as a coloured chip. */
    static final class StatusCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(sel ? t.getSelectionBackground() : t.getBackground());
            GridBagConstraints g = new GridBagConstraints();
            g.anchor = GridBagConstraints.LINE_START;
            g.weightx = 1;
            g.insets = new Insets(0, 16, 0, 0);
            if (v instanceof TicketStatus s) p.add(chip(s), g);
            return p;
        }
    }

    static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** A toolbar button, a little smaller than Buttons.primary / secondary. */
    static JButton button(String text, boolean primary) {
        JButton b = new JButton(text);
        b.setFont(Theme.font(Font.BOLD, 13));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setPreferredSize(new Dimension(b.getPreferredSize().width + 24, 40));
        b.setBackground(primary ? Theme.PRIMARY : Theme.SURFACE);
        b.setForeground(primary ? Color.WHITE : Theme.PRIMARY_TEXT);
        return b;
    }

    /** HTML-safe text. */
    static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** A muted paragraph wrapped at {@code width} pixels. */
    public static JLabel wrapLabel(String text, int width) {
        return label(wrap(text, width), Theme.font(Font.PLAIN, 14), Theme.MUTED);
    }

    /** A block of text wrapped at {@code width} pixels, aligned for the interface language. */
    static String wrap(String text, int width) {
        // French or English typed by a student, shown in the Arabic layout: marked left-to-right so "(…)" is not mirrored
        return "<html><div" + I18n.htmlAlign() + " style='width:" + width + "px'>" + escape(I18n.latinInRtl(text)).replace("\n", "<br>") + "</div></html>";
    }
}
