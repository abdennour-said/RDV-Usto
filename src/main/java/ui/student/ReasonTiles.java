package ui.student;

import ui.common.Feedback;
import ui.common.I18n;
import ui.common.NavIcon;
import ui.common.RtlBoxLayout;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The motif of the appointment, as a grid of cards (one per usual motif of the service, each with an
 * icon) instead of a list. The chosen card is tinted with a tick. "Autre demande" opens a field where
 * the student writes the motif in their own words. The cards are toggle buttons in a group: Tab and
 * Space work, and screen readers read them.
 */
final class ReasonTiles extends JPanel {
    static final String OTHER = "Autre demande";
    private static final int MAX_OTHER = 120;

    private final JPanel grid = new JPanel(new GridLayout(0, 3, 12, 12));
    private final JPanel otherBox;
    private final JTextField otherField = new JTextField();
    private final List<Tile> tiles = new ArrayList<>();
    private final Consumer<String> onChange;
    private ButtonGroup group = new ButtonGroup();
    private boolean filling;

    /** @param onChange receives the motif ("" while none is chosen, or "Autre" without a text yet) */
    ReasonTiles(Consumer<String> onChange) {
        this.onChange = onChange;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setAlignmentX(Component.LEFT_ALIGNMENT);
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(grid);

        otherBox = new JPanel();
        otherBox.setOpaque(false);
        otherBox.setLayout(new RtlBoxLayout(otherBox, BoxLayout.Y_AXIS));
        otherBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        otherBox.add(Box.createVerticalStrut(14));
        JLabel title = new JLabel(I18n.t("Précisez votre motif *"));
        title.setFont(Theme.font(Font.BOLD, 13));
        title.setForeground(Theme.DARK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        otherBox.add(title);
        otherBox.add(Box.createVerticalStrut(6));
        otherField.putClientProperty("JTextField.placeholderText", I18n.t("Ex. Correction de mon nom sur l'attestation"));
        otherField.putClientProperty("JTextField.padding", new Insets(0, 12, 0, 12));
        otherField.setFont(Theme.BODY);
        otherField.setBackground(Theme.CREAM);
        otherField.setAlignmentX(Component.LEFT_ALIGNMENT);
        otherField.setPreferredSize(new Dimension(100, 42));
        otherField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        otherField.getAccessibleContext().setAccessibleName(I18n.t("Précisez votre motif"));
        otherField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { fire(); }
            @Override public void removeUpdate(DocumentEvent e) { fire(); }
            @Override public void changedUpdate(DocumentEvent e) { fire(); }
        });
        otherBox.add(otherField);
        otherBox.setVisible(false);
        add(otherBox);
    }

    /** New list of motifs (French names, as in the code); {@code current} is restored when it is one of them. */
    void setReasons(List<String> frReasons, String current) {
        filling = true;
        grid.removeAll();
        tiles.clear();
        group = new ButtonGroup();
        for (String fr : frReasons) {
            Tile t = new Tile(fr);
            group.add(t);
            tiles.add(t);
            grid.add(t);
        }
        otherField.setText("");
        otherBox.setVisible(false);
        if (current != null && !current.isBlank()) {
            Tile match = tiles.stream().filter(t -> I18n.t(t.fr).equals(current)).findFirst().orElse(null);
            if (match != null && !match.fr.equals(OTHER)) {
                match.setSelected(true);
            } else {
                tiles.stream().filter(t -> t.fr.equals(OTHER)).findFirst().ifPresent(t -> t.setSelected(true));
                if (!I18n.t(OTHER).equals(current)) otherField.setText(current);
                otherBox.setVisible(true);
            }
        }
        filling = false;
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
        revalidate();
        repaint();
    }

    /** What is written into the appointment: the chosen motif, or the student's own words for "Autre". */
    private void fire() {
        if (filling) return;
        Tile chosen = tiles.stream().filter(JToggleButton::isSelected).findFirst().orElse(null);
        String reason;
        if (chosen == null) reason = "";
        else if (chosen.fr.equals(OTHER)) {
            String own = otherField.getText().strip();
            if (own.length() > MAX_OTHER) own = own.substring(0, MAX_OTHER);
            reason = own;                                            // empty until the student writes it
        } else reason = I18n.t(chosen.fr);
        onChange.accept(reason);
    }

    private void choose(Tile t) {
        boolean other = t.fr.equals(OTHER);
        otherBox.setVisible(other);
        revalidate();
        repaint();
        if (other) otherField.requestFocusInWindow();
        fire();
    }

    /** One motif: a card with its icon in a circle and its name; tinted with a tick when chosen. */
    private final class Tile extends JToggleButton {
        final String fr;
        private final NavIcon icon;
        private final Feedback.Press press = new Feedback.Press(this, 0.97);

        @Override public void paint(Graphics g) {
            Graphics2D g2 = press.scaled(g);
            super.paint(g2);
            g2.dispose();
        }

        Tile(String fr) {
            super(I18n.t(fr));
            this.fr = fr;
            this.icon = new NavIcon(iconFor(fr), 20);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(180, 64));
            getAccessibleContext().setAccessibleName(I18n.t("Motif : ") + I18n.t(fr));
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            addActionListener(e -> choose(this));
            addMouseListener(press.listener());
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean on = isSelected(), hover = getModel().isRollover();
            boolean ltr = getComponentOrientation().isLeftToRight();

            g2.setColor(on ? Theme.PEACH : hover ? Theme.HOVER : Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 14, 14);
            g2.setColor(on ? Theme.PRIMARY : isFocusOwner() ? Theme.ACCENT : Theme.BORDER);
            g2.setStroke(new BasicStroke(on || isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, 14, 14);

            // icon in a circle
            int d = 36, cx = ltr ? 14 : w - 14 - d, cy = (h - d) / 2;
            g2.setColor(on ? Theme.PRIMARY : Theme.SOFT);
            g2.fillOval(cx, cy, d, d);
            icon.setColor(on ? Color.WHITE : Theme.PRIMARY_TEXT);
            icon.paintIcon(this, g2, cx + (d - 20) / 2, cy + (d - 20) / 2);

            // name (two lines at most)
            g2.setFont(Theme.font(on ? Font.BOLD : Font.PLAIN, 13));
            g2.setColor(Theme.DARK);
            FontMetrics fm = g2.getFontMetrics();
            int textX = ltr ? cx + d + 12 : 12, room = w - d - 14 - 12 - 26;
            List<String> lines = lines(getText(), fm, room);
            int lineH = fm.getHeight(), top = (h - lineH * lines.size()) / 2 + fm.getAscent();
            for (int i = 0; i < lines.size(); i++) {
                String l = lines.get(i);
                int x = ltr ? textX : w - d - 14 - 12 - fm.stringWidth(l);
                g2.drawString(l, x, top + i * lineH);
            }

            // tick in the corner when chosen
            if (on) {
                int t = 18, tx = ltr ? w - t - 8 : 8, ty = 8;
                g2.setColor(Theme.PRIMARY);
                g2.fillOval(tx, ty, t, t);
                Path2D tick = new Path2D.Float();
                tick.moveTo(tx + 5, ty + 9.5);
                tick.lineTo(tx + 8, ty + 12.5);
                tick.lineTo(tx + 13, ty + 6);
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(tick);
            }
            g2.dispose();
        }
    }

    /** Splits a name on spaces into at most two lines that fit {@code room} pixels. */
    private static List<String> lines(String text, FontMetrics fm, int room) {
        List<String> out = new ArrayList<>();
        if (fm.stringWidth(text) <= room) {
            out.add(text);
            return out;
        }
        String[] words = text.split(" ");
        StringBuilder first = new StringBuilder();
        int i = 0;
        while (i < words.length && fm.stringWidth(first + (first.length() > 0 ? " " : "") + words[i]) <= room) {
            if (first.length() > 0) first.append(' ');
            first.append(words[i++]);
        }
        if (first.length() == 0) first.append(words[i++]);
        out.add(first.toString());
        StringBuilder rest = new StringBuilder();
        for (; i < words.length; i++) rest.append(rest.length() > 0 ? " " : "").append(words[i]);
        String r = rest.toString();
        while (r.length() > 1 && fm.stringWidth(r) > room) r = r.substring(0, r.length() - 2) + "…";
        if (!r.isEmpty()) out.add(r);
        return out;
    }

    /** An icon that suggests the motif (line icons of the menu). */
    private static String iconFor(String fr) {
        return switch (fr) {
            case "Attestation de scolarité", "Documents de départ", "Demande de bourse" -> "reports";
            case "Relevé de notes" -> "stats";
            case "Réinscription", "Choix de master" -> "mine";
            case "Suivi de dossier" -> "appointments";
            case "Retrait de diplôme", "Projet professionnel" -> "managers";
            case "Réorientation" -> "dashboard";
            case "Recherche de stage", "Associations étudiantes" -> "users";
            case "Hébergement", "Mobilité internationale" -> "services";
            case "Programme Erasmus+" -> "announcements";
            case "Aide sociale" -> "faq";
            case "Convention de stage", "Attestation de stage", "Dépôt de document" -> "reports";
            case "Sujet de PFE", "Encadrement du PFE" -> "students";
            case "Soutenance" -> "users";
            case "Consultation de copie", "Réclamation de note" -> "stats";
            case "Examen de rattrapage", "Calendrier des examens" -> "appointments";
            case "Absence justifiée" -> "mine";
            case "Accès au laboratoire", "Réservation d'un poste" -> "department";
            case "Compte informatique" -> "lock";
            case "Installation d'un logiciel" -> "settings";
            case "Demande d'information" -> "faq";
            default -> "help";
        };
    }
}
