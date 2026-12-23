package ui.common;

import model.RequestStatus;

import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.TableCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/** Draws a RequestStatus value as a colored chip in a table cell (student and manager screens). */
public class RequestStatusCell implements TableCellRenderer {

    public static Color background(RequestStatus s) {
        return switch (s) {
            case NEW       -> Theme.WARNING_BG;
            case IN_REVIEW -> Theme.SOFT;
            case ACCEPTED  -> Theme.SUCCESS_BG;
            case REJECTED  -> Theme.ERROR_BG;
        };
    }

    public static Color foreground(RequestStatus s) {
        return switch (s) {
            case NEW       -> Theme.WARNING;
            case IN_REVIEW -> Theme.PRIMARY_TEXT;
            case ACCEPTED  -> Theme.SUCCESS;
            case REJECTED  -> Theme.ERROR;
        };
    }

    @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                             boolean foc, int r, int c) {
        RequestStatus s = (RequestStatus) v;
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(true);
        p.setBackground(sel ? t.getSelectionBackground() : t.getBackground());
        GridBagConstraints g = new GridBagConstraints();
        g.anchor = GridBagConstraints.LINE_START;
        g.weightx = 1;
        g.insets = new Insets(0, 16, 0, 0);
        p.add(new StatusChip(s.label(), background(s), foreground(s)), g);
        return p;
    }
}