package ui.common;

import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.ButtonGroup;
import javax.swing.ButtonModel;
import javax.swing.DefaultButtonModel;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JRadioButton;
import javax.swing.JTable;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Container;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Accessibility for people who use the keyboard only or a screen reader (VoiceOver, NVDA, JAWS).
 * <ul>
 *   <li>{@link #install()}: the arrow keys move between the buttons of a group (tabs, filters, language,
 *       settings menu). Swing puts only the chosen button of a group in the Tab order and gives the
 *       others no key, so they could only be reached with the mouse.</li>
 *   <li>{@link #fillMissingNames}: a field without a spoken name gets its placeholder text as name.</li>
 *   <li>{@link #tableKeys}: Entrée opens the row, Espace ticks it, as a click does.</li>
 * </ul>
 */
public final class A11y {
    private A11y() {}

    private static boolean installed;

    /** Once, when the application starts. */
    public static void install() {
        if (installed) return;
        installed = true;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED || e.getModifiersEx() != 0) return false;
            int k = e.getKeyCode();
            if (k != KeyEvent.VK_LEFT && k != KeyEvent.VK_RIGHT && k != KeyEvent.VK_UP && k != KeyEvent.VK_DOWN) return false;
            if (!(e.getComponent() instanceof JToggleButton b) || b instanceof JRadioButton) return false;   // radio buttons already do it
            List<AbstractButton> group = groupOf(b);
            if (group.size() < 2) return false;
            boolean ltr = b.getComponentOrientation().isLeftToRight();
            boolean forward = k == KeyEvent.VK_DOWN || (k == KeyEvent.VK_RIGHT) == ltr;
            int i = group.indexOf(b);
            for (int step = 1; step < group.size(); step++) {
                AbstractButton next = group.get(Math.floorMod(i + (forward ? step : -step), group.size()));
                if (next.isShowing() && next.isEnabled()) {
                    next.requestFocusInWindow();
                    next.doClick(0);                      // choosing it does what a click does
                    return true;
                }
            }
            return false;
        });
    }

    /** The buttons of {@code b}'s group, in their order, or an empty list when it has no group. */
    private static List<AbstractButton> groupOf(AbstractButton b) {
        ButtonModel m = b.getModel();
        ButtonGroup g = m instanceof DefaultButtonModel d ? d.getGroup() : null;
        return g == null ? List.of() : Collections.list(g.getElements());
    }

    /**
     * Gives a spoken name to every field and list of {@code root} that has none: its placeholder text,
     * else its tooltip, else the label set "for" it. Called for every page the window shows.
     */
    public static void fillMissingNames(Container root) {
        List<Component> all = new ArrayList<>();
        collect(root, all);
        for (Component c : all) {
            if (!(c instanceof JTextComponent || c instanceof JComboBox || c instanceof JTable || c instanceof AbstractButton)) continue;
            JComponent j = (JComponent) c;
            String name = j.getAccessibleContext().getAccessibleName();
            if (name != null && !name.isBlank()) continue;
            Object placeholder = j.getClientProperty("JTextField.placeholderText");
            String found = placeholder instanceof String s && !s.isBlank() ? s.replace("…", "").replace("‏", "").strip()
                    : j.getToolTipText() != null ? j.getToolTipText()
                    : labelFor(root, c);
            if (found != null) j.getAccessibleContext().setAccessibleName(found);
        }
    }

    private static void collect(Component c, List<Component> out) {
        out.add(c);
        if (c instanceof Container k) for (Component ch : k.getComponents()) collect(ch, out);
    }

    private static String labelFor(Container root, Component c) {
        List<Component> all = new ArrayList<>();
        collect(root, all);
        for (Component k : all) {
            if (k instanceof JLabel l && l.getLabelFor() == c && l.getText() != null) return l.getText().replaceAll("<[^>]+>", "").replace("*", "").strip();
        }
        return null;
    }

    /**
     * The keyboard on a table, like the mouse: Entrée opens the selected row ({@code open}), Espace ticks
     * it ({@code toggle}, null when the table has no check boxes). {@code name} is what a screen reader
     * says when the table gets the focus.
     */
    public static void tableKeys(JTable table, String name, IntConsumer open, IntConsumer toggle) {
        String help = (open != null ? I18n.t("Entrée pour ouvrir la ligne") : "")
                + (toggle != null ? (open != null ? ", " : "") + I18n.t("Espace pour la cocher") : "");
        table.getAccessibleContext().setAccessibleName(help.isEmpty() ? name : name + ". " + help + ".");
        if (open != null) {
            table.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "a11yOpen");
            table.getActionMap().put("a11yOpen", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent e) {
                    int row = table.getSelectedRow();
                    if (row >= 0) open.accept(row);
                }
            });
        }
        if (toggle != null) {
            table.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "a11yToggle");
            table.getActionMap().put("a11yToggle", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent e) {
                    int row = table.getSelectedRow();
                    if (row >= 0) toggle.accept(row);
                }
            });
        }
        // the first Tab into the table lands on a row, so the arrows work at once
        table.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) {
                if (table.getSelectedRow() < 0 && table.getRowCount() > 0) table.changeSelection(0, 0, false, false);
            }
        });
    }

    /**
     * Makes a hand-drawn component work like a button from the keyboard: Tab reaches it, Entrée or Espace
     * does what a click does, and it repaints when it gets or loses the focus (to draw its focus ring).
     */
    public static void keyboardClick(JComponent c, Runnable click) {
        c.setFocusable(true);
        for (String k : new String[]{"ENTER", "SPACE"}) c.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(k), "a11yClick");
        c.getActionMap().put("a11yClick", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { click.run(); }
        });
        c.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { c.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { c.repaint(); }
        });
    }

    /** The focus ring of a hand-drawn component: drawn when it has the keyboard focus. */
    public static void focusRing(java.awt.Graphics2D g2, JComponent c, int arc) {
        if (!c.isFocusOwner()) return;
        g2.setColor(Theme.ACCENT);
        g2.setStroke(new java.awt.BasicStroke(2f));
        g2.drawRoundRect(1, 1, c.getWidth() - 3, c.getHeight() - 3, arc, arc);
    }

    /**
     * Everything this class can fix on its own, for a page or a window just built: spoken names
     * ({@link #fillMissingNames}) and text links that only the mouse could click ({@link #keyboardLinks}).
     */
    public static void retrofit(Container root) {
        fillMissingNames(root);
        keyboardLinks(root);
    }

    /**
     * A text that acts as a link ("Mot de passe oublié ?", "Tout voir →", "‹" / "›"): a label with a
     * click listener and the hand cursor. It becomes reachable with Tab, Entrée or Espace click it, and it
     * is underlined in the accent colour while it has the focus.
     */
    public static void keyboardLinks(Container root) {
        List<Component> all = new ArrayList<>();
        collect(root, all);
        for (Component c : all) {
            if (!(c instanceof JLabel l) || l.getClientProperty("a11yLink") != null) continue;
            boolean hand = l.isCursorSet() && l.getCursor().getType() == java.awt.Cursor.HAND_CURSOR;
            boolean clicks = java.util.Arrays.stream(l.getMouseListeners()).anyMatch(m -> !m.getClass().getName().startsWith("javax."));
            if (!hand || !clicks) continue;
            l.putClientProperty("a11yLink", Boolean.TRUE);
            l.setFocusable(true);
            Runnable click = () -> {
                long now = System.currentTimeMillis();
                for (java.awt.event.MouseListener m : l.getMouseListeners()) {
                    m.mousePressed(new java.awt.event.MouseEvent(l, java.awt.event.MouseEvent.MOUSE_PRESSED, now, 0, 1, 1, 1, false, java.awt.event.MouseEvent.BUTTON1));
                    m.mouseReleased(new java.awt.event.MouseEvent(l, java.awt.event.MouseEvent.MOUSE_RELEASED, now, 0, 1, 1, 1, false, java.awt.event.MouseEvent.BUTTON1));
                    m.mouseClicked(new java.awt.event.MouseEvent(l, java.awt.event.MouseEvent.MOUSE_CLICKED, now, 0, 1, 1, 1, false, java.awt.event.MouseEvent.BUTTON1));
                }
            };
            for (String k : new String[]{"ENTER", "SPACE"}) l.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(k), "a11yLink");
            l.getActionMap().put("a11yLink", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent e) { click.run(); }
            });
            javax.swing.border.Border normal = l.getBorder();
            java.awt.Insets in = normal == null ? new java.awt.Insets(0, 0, 0, 0) : normal.getBorderInsets(l);
            l.addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) {
                    l.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                            javax.swing.BorderFactory.createEmptyBorder(in.top, in.left, Math.max(0, in.bottom - 2), in.right),
                            javax.swing.BorderFactory.createMatteBorder(0, 0, 2, 0, Theme.ACCENT)));
                }
                @Override public void focusLost(java.awt.event.FocusEvent e) { l.setBorder(normal); }
            });
            String text = l.getText() == null ? "" : l.getText().replaceAll("<[^>]+>", "").replace("→", "").replace("←", "").strip();
            if (text.equals("‹")) text = I18n.t("Semaine précédente");
            if (text.equals("›")) text = I18n.t("Semaine suivante");
            l.getAccessibleContext().setAccessibleName(text);
            l.getAccessibleContext().setAccessibleDescription(I18n.t("lien"));
        }
    }
}
