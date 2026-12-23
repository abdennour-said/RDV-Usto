package ui.common;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;

/**
 * Table cell "photo + name" (and an optional grey second line). Put a {@link Person} in the table model;
 * its toString() is the name, so sorting and text filters keep working.
 * After filling the table, call {@link #loadPhotos} so the photos appear as soon as they are loaded.
 */
public class PersonCell implements TableCellRenderer {

    /** What a person cell shows. {@code subLine} may be null. */
    public record Person(int userId, String name, String subLine) {
        public Person(int userId, String name) { this(userId, name, null); }
        @Override public String toString() { return name; }
    }

    private final int size;

    public PersonCell() { this(30); }

    public PersonCell(int avatarSize) { this.size = avatarSize; }

    @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.setOpaque(true);
        p.setBackground(t.getBackground());
        p.setBorder(BorderFactory.createEmptyBorder(0, 16, 0, 8));
        if (!(v instanceof Person person)) {
            p.add(text(v == null ? "" : v.toString(), Font.BOLD, 14, true), BorderLayout.CENTER);
            return p;
        }
        JPanel holder = new JPanel(new java.awt.GridBagLayout());          // keeps the photo vertically centred
        holder.setOpaque(false);
        holder.add(new AvatarView(person.userId(), person.name(), size));
        p.add(holder, BorderLayout.LINE_START);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new RtlBoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(Box.createVerticalGlue());
        texts.add(text(person.name(), Font.BOLD, 14, true));
        if (person.subLine() != null) texts.add(text(person.subLine(), Font.PLAIN, 12, false));
        texts.add(Box.createVerticalGlue());
        p.add(texts, BorderLayout.CENTER);
        return p;
    }

    /** Loads the photos of the people now in the table, then repaints it. */
    public static void loadPhotos(JTable table, int column) {
        List<Integer> ids = new ArrayList<>();
        for (int r = 0; r < table.getModel().getRowCount(); r++) {
            if (table.getModel().getValueAt(r, column) instanceof Person p) ids.add(p.userId());
        }
        Avatars.load(ids, table::repaint);
    }

    /** "photo + name" for a detail page row (InfoRow.chip). */
    public static JComponent inline(int userId, String name) {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.setOpaque(false);
        p.add(new AvatarView(userId, name, 30), BorderLayout.LINE_START);
        p.add(text(name, Font.BOLD, 15, true), BorderLayout.CENTER);
        return p;
    }

    private static JLabel text(String s, int style, int size, boolean main) {
        JLabel l = new JLabel(s);
        l.setFont(Theme.font(style, size));
        l.setForeground(main ? Theme.DARK : Theme.MUTED);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}
