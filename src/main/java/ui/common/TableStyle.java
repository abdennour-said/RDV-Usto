package ui.common;

import model.AppointmentStatus;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

public final class TableStyle {
    private TableStyle() {}

    /** Gives a JTable the look used on every screen: tall rows, light lines, beige header. */
    public static void apply(JTable table) {
        table.setRowHeight(58);                     // airy rows, like USTO-Pay's lists
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(Theme.BORDER);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFont(Theme.BODY);
        table.setBackground(Theme.SURFACE);
        table.setSelectionBackground(Theme.PEACH);
        table.setSelectionForeground(Theme.DARK);
        table.setFillsViewportHeight(true);
        JTableHeader h = table.getTableHeader();
        h.setReorderingAllowed(false);
        h.setPreferredSize(new Dimension(100, 38));
        h.setDefaultRenderer(new HeaderCell());
    }

    /** Puts the table in a white rounded card with a scroll bar. */
    public static RoundedPanel card(JTable table) {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout());
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setPreferredSize(new Dimension(100, 400));
        card.setMinimumSize(new Dimension(0, 160));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        sp.getViewport().setBackground(Theme.SURFACE);
        card.add(sp, BorderLayout.CENTER);
        return card;
    }

    /**
     * Puts the table in a white rounded card whose height follows the number of rows. There is no scroll
     * bar of its own, so the mouse wheel always scrolls the whole page.
     */
    public static RoundedPanel flowCard(JTable table) {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER) {
            private int fit() {
                java.awt.Component south = ((BorderLayout) getLayout()).getLayoutComponent(BorderLayout.SOUTH);
                int strip = south != null && south.isVisible() ? south.getPreferredSize().height : 0;   // selection strip
                return 16 + table.getTableHeader().getPreferredSize().height
                        + Math.max(3, table.getRowCount()) * (table.getRowHeight() + 1) + strip;
            }
            @Override public Dimension getPreferredSize() { return new Dimension(100, fit()); }
            @Override public Dimension getMinimumSize()   { return new Dimension(0, fit()); }
            @Override public Dimension getMaximumSize()   { return new Dimension(Integer.MAX_VALUE, fit()); }
        };
        card.setLayout(new BorderLayout());
        card.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        table.setFillsViewportHeight(false);
        card.add(table.getTableHeader(), BorderLayout.NORTH);
        card.add(table, BorderLayout.CENTER);
        return card;
    }

    public static class HeaderCell extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
            super.getTableCellRendererComponent(t, v, false, false, r, c);
            // a list's quiet column titles: small grey text on the card, a hairline under them
            setBackground(Theme.SURFACE);
            setForeground(Theme.MUTED);
            setFont(Theme.font(Font.BOLD, 12));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                    BorderFactory.createEmptyBorder(0, 16, 0, 16)));
            return this;
        }
    }

    /**
     * Makes one column header sortable: a click sorts ascending, the next one descending, and so on.
     * The header shows a small arrow (none until the first click). The screen keeps the state and does
     * the sorting in {@code toggle} (its rows are its own lists, not a Swing row sorter).
     *
     * @param ascending current state: null = not sorted yet, true = ascending, false = descending
     */
    public static void sortable(JTable table, int column, java.util.function.Supplier<Boolean> ascending, Runnable toggle) {
        table.getColumnModel().getColumn(column).setHeaderRenderer(new HeaderCell() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
                super.getTableCellRendererComponent(t, v, sel, foc, r, c);
                Boolean asc = ascending.get();
                setIcon(new SortArrow(asc));
                setHorizontalTextPosition(LEADING);
                setIconTextGap(6);
                setToolTipText(asc == null ? I18n.t("Cliquez pour trier par date")
                        : asc ? I18n.t("Du plus ancien au plus récent (cliquez pour inverser)")
                              : I18n.t("Du plus récent au plus ancien (cliquez pour inverser)"));
                return this;
            }
        });
        javax.swing.table.JTableHeader header = table.getTableHeader();
        header.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (header.columnAtPoint(e.getPoint()) == column) {
                    toggle.run();
                    header.repaint();
                }
            }
        });
        header.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
            @Override public void mouseMoved(java.awt.event.MouseEvent e) {
                header.setCursor(header.columnAtPoint(e.getPoint()) == column
                        ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR) : java.awt.Cursor.getDefaultCursor());
            }
        });
    }

    /** Up / down triangle (or both, faint, while the column is not sorted). */
    private static final class SortArrow implements javax.swing.Icon {
        private final Boolean asc;
        SortArrow(Boolean asc) { this.asc = asc; }
        @Override public int getIconWidth() { return 10; }
        @Override public int getIconHeight() { return 12; }
        @Override public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            if (asc == null || asc) {
                g2.setColor(asc == null ? Theme.DISABLED : Theme.PRIMARY);
                g2.fillPolygon(new int[]{x, x + 10, x + 5}, new int[]{y + 5, y + 5, y}, 3);
            }
            if (asc == null || !asc) {
                g2.setColor(asc == null ? Theme.DISABLED : Theme.PRIMARY);
                g2.fillPolygon(new int[]{x, x + 10, x + 5}, new int[]{y + 7, y + 7, y + 12}, 3);
            }
            g2.dispose();
        }
    }

    public static class TextCell extends DefaultTableCellRenderer {
        private final boolean bold;
        public TextCell(boolean bold) { this.bold = bold; }
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
            super.getTableCellRendererComponent(t, v, sel, false, r, c);
            setBorder(BorderFactory.createEmptyBorder(0, 16, 0, 16));
            setFont(Theme.font(bold ? Font.BOLD : Font.PLAIN, 14));
            setForeground(Theme.DARK);
            return this;
        }
    }

    /** Draws an AppointmentStatus value as a colored chip. */
    public static class StatusCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(sel ? t.getSelectionBackground() : t.getBackground());
            GridBagConstraints g = new GridBagConstraints();
            g.anchor = GridBagConstraints.LINE_START;
            g.weightx = 1;
            g.insets = new Insets(0, 16, 0, 0);
            p.add(new StatusChip((AppointmentStatus) v), g);
            return p;
        }
    }
}