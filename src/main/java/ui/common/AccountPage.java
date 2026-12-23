package ui.common;

import model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The account page shared by the three roles (student "Mon compte", manager and admin "Paramètres").
 *
 * At the top, a banner says who you are: photo, name, e-mail, a role chip and a few facts (matricule,
 * service...). Under it, a menu on the side (Profil, Apparence, Sécurité) shows one section at a time
 * in a card, so the page stays short. The open section is remembered while the app runs, so after a
 * change of language (the window is rebuilt) the same section is shown again.
 */
public class AccountPage extends JPanel {

    /** One figure of the banner; the value is a label so the screen can fill it once data is loaded. */
    public record Fact(String title, JLabel value) {}

    /** One entry of the side menu and what it shows. */
    public record Section(String key, String icon, String title, String subtitle, JComponent body) {}

    private static final Map<String, String> lastSection = new HashMap<>();   // page id -> section key

    private final String pageId;
    private final JPanel content = new JPanel(new BorderLayout());
    private final Map<String, NavButton> buttons = new HashMap<>();

    public AccountPage(User user, String breadcrumb, String title, String subtitle,
                       String roleChip, List<Fact> facts, List<Section> sections) {
        this.pageId = user.role() + ":" + user.id();
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 28, 40));

        add(new PageHeader(breadcrumb, title, subtitle));
        add(Box.createVerticalStrut(22));
        add(banner(user, roleChip, facts));
        add(Box.createVerticalStrut(20));

        JPanel body = new JPanel(new BorderLayout(20, 0));
        body.setOpaque(false);
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(nav(sections), BorderLayout.LINE_START);
        content.setOpaque(false);
        body.add(content, BorderLayout.CENTER);
        add(body);
        add(Box.createVerticalGlue());

        String first = lastSection.getOrDefault(pageId, sections.get(0).key());
        Section start = sections.stream().filter(s -> s.key().equals(first)).findFirst().orElse(sections.get(0));
        show(start);
    }

    // =====================================================================
    // Banner
    // =====================================================================
    /**
     * Who you are: photo, name, e-mail and role on the first row; the facts (matricule, service...) on a
     * second row that shares the whole width, so nothing overlaps in a narrow window. A long value is
     * shortened with "…" and shown in full in its tooltip.
     */
    private JComponent banner(User user, String roleChip, List<Fact> facts) {
        RoundedPanel b = new RoundedPanel(18, Theme.HIGHLIGHT, Theme.WARM_BORDER);
        b.setLayout(new RtlBoxLayout(b, BoxLayout.Y_AXIS));
        b.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel top = new JPanel(new BorderLayout(18, 0));
        top.setOpaque(false);
        top.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(new AvatarView(user.id(), user.fullName(), 72).withRing(), BorderLayout.LINE_START);
        JPanel who = new JPanel();
        who.setOpaque(false);
        who.setLayout(new RtlBoxLayout(who, BoxLayout.Y_AXIS));
        who.add(Box.createVerticalGlue());
        who.add(label(user.fullName(), Theme.font(Font.BOLD, 22), Theme.DARK));
        who.add(Box.createVerticalStrut(2));
        who.add(label(user.email(), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        who.add(Box.createVerticalStrut(8));
        JComponent chip = new Chip(roleChip);
        chip.setAlignmentX(Component.LEFT_ALIGNMENT);
        who.add(chip);
        who.add(Box.createVerticalGlue());
        top.add(who, BorderLayout.CENTER);
        top.setMaximumSize(new Dimension(Integer.MAX_VALUE, top.getPreferredSize().height));
        b.add(top);

        if (!facts.isEmpty()) {
            b.add(Box.createVerticalStrut(16));
            JComponent line = divider();
            line.setBackground(Theme.WARM_BORDER);
            b.add(line);
            b.add(Box.createVerticalStrut(14));
            JPanel row = new JPanel(new java.awt.GridLayout(1, facts.size(), 24, 0));
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            for (Fact f : facts) {
                JPanel cell = new JPanel();
                cell.setOpaque(false);
                cell.setLayout(new RtlBoxLayout(cell, BoxLayout.Y_AXIS));
                cell.add(label(f.title(), Theme.font(Font.PLAIN, 12), Theme.MUTED));
                cell.add(Box.createVerticalStrut(3));
                JLabel v = f.value();
                v.setFont(Theme.font(Font.BOLD, 15));
                v.setForeground(Theme.DARK);
                v.setAlignmentX(Component.LEFT_ALIGNMENT);
                v.setMinimumSize(new Dimension(0, v.getPreferredSize().height));   // may shrink: shortened with "…"
                v.setToolTipText(v.getText());
                v.addPropertyChangeListener("text", e -> v.setToolTipText(v.getText()));
                cell.add(v);
                cell.setMinimumSize(new Dimension(0, cell.getPreferredSize().height));
                row.add(cell);
            }
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height + 4));
            b.add(row);
        }
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, b.getPreferredSize().height));
        return b;
    }

    /** The role, in a small rounded label. */
    private static final class Chip extends JLabel {
        Chip(String text) {
            super(text);
            setFont(Theme.font(Font.BOLD, 12));
            setForeground(Theme.PRIMARY_TEXT);
            setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.PEACH);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
            g2.setColor(Theme.WARM_BORDER);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
            g2.dispose();
            super.paintComponent(g);
        }

        @Override public Dimension getMaximumSize() { return getPreferredSize(); }
    }

    // =====================================================================
    // Side menu and the open section
    // =====================================================================
    private JComponent nav(List<Section> sections) {
        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new RtlBoxLayout(list, BoxLayout.Y_AXIS));
        ButtonGroup group = new ButtonGroup();
        for (Section s : sections) {
            NavButton b = new NavButton(s);
            b.addActionListener(e -> show(s));
            group.add(b);
            buttons.put(s.key(), b);
            list.add(b);
            list.add(Box.createVerticalStrut(4));
        }
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(list, BorderLayout.NORTH);
        holder.setPreferredSize(new Dimension(220, 10));
        return holder;
    }

    private void show(Section s) {
        lastSection.put(pageId, s.key());
        NavButton b = buttons.get(s.key());
        if (b != null) b.setSelected(true);

        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(22, 28, 24, 28));
        card.add(label(s.title(), Theme.font(Font.BOLD, 19), Theme.DARK));
        card.add(Box.createVerticalStrut(3));
        card.add(label(s.subtitle(), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        card.add(Box.createVerticalStrut(16));
        card.add(divider());
        card.add(Box.createVerticalStrut(18));
        s.body().setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(s.body());

        content.removeAll();
        content.add(card, BorderLayout.NORTH);
        content.revalidate();
        content.repaint();
    }

    /** One entry of the side menu: icon + title; tinted with an accent bar when open. */
    private static final class NavButton extends JToggleButton {
        private final NavIcon icon;

        NavButton(Section s) {
            super(s.title());
            this.icon = new NavIcon(s.icon(), 20);
            setFont(Theme.font(Font.PLAIN, 14));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setPreferredSize(new Dimension(220, 46));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
            getAccessibleContext().setAccessibleName(s.title());
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean ltr = getComponentOrientation().isLeftToRight();
            boolean on = isSelected();
            if (on || getModel().isRollover()) {
                g2.setColor(on ? Theme.PEACH : Theme.HOVER);
                g2.fillRoundRect(0, 0, w, h, 12, 12);
            }
            // selected: the tint alone, like the window's own menu (no bar on the edge)
            if (isFocusOwner()) {
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRoundRect(1, 1, w - 3, h - 3, 12, 12);
            }
            Color ink = on ? Theme.PRIMARY_TEXT : Theme.DARK;
            icon.setColor(on ? Theme.PRIMARY_TEXT : Theme.MUTED);
            int iconX = ltr ? 16 : w - 16 - 20;
            icon.paintIcon(this, g2, iconX, (h - 20) / 2);
            g2.setFont(Theme.font(on ? Font.BOLD : Font.PLAIN, 14));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(ink);
            int tx = ltr ? 48 : w - 48 - fm.stringWidth(getText());
            g2.drawString(getText(), tx, Theme.baseline(fm, h));
            g2.dispose();
        }
    }

    // =====================================================================
    // Pieces the screens use to build their sections
    // =====================================================================
    public static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    public static JComponent divider() {
        JPanel d = new JPanel();
        d.setBackground(Theme.BORDER);
        d.setAlignmentX(Component.LEFT_ALIGNMENT);
        d.setPreferredSize(new Dimension(100, 1));
        d.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return d;
    }

    /** A vertical column for a section body. */
    public static JPanel column() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    /** A title above a text field (the field fills the width). */
    public static JPanel field(String title, javax.swing.JTextField input, String placeholder) {
        JPanel p = column();
        p.add(label(title, Theme.font(Font.BOLD, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(6));
        if (placeholder != null) input.putClientProperty("JTextField.placeholderText", placeholder);
        input.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        input.setFont(Theme.BODY);
        input.setBackground(Theme.CREAM);
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setPreferredSize(new Dimension(100, 42));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        input.getAccessibleContext().setAccessibleName(title);
        p.add(input);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    /** Two parts side by side, each half of the width. */
    public static JPanel twoColumns(JComponent a, JComponent b) {
        JPanel row = new JPanel(new java.awt.GridLayout(1, 2, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(a);
        row.add(b);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** The section's message on the start side and its button on the end side. */
    public static JPanel actions(JLabel message, javax.swing.JButton button) {
        JPanel row = new JPanel(new BorderLayout(16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(message, BorderLayout.CENTER);
        button.setPreferredSize(new Dimension(button.getPreferredSize().width + 8, 42));
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        end.setOpaque(false);
        end.add(button);
        row.add(end, BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** A title above any control (date picker, list...). */
    public static JPanel labeled(String title, JComponent control) {
        JPanel p = column();
        p.add(label(title, Theme.font(Font.BOLD, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(6));
        control.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (control.getPreferredSize().height < 42) control.setPreferredSize(new Dimension(control.getPreferredSize().width, 42));
        control.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(42, control.getPreferredSize().height)));
        p.add(control);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    /** A whole number between {@code min} and {@code max}, typed or changed with the arrows. */
    public static javax.swing.JSpinner spinner(int value, int min, int max) {
        javax.swing.JSpinner sp = new javax.swing.JSpinner(new javax.swing.SpinnerNumberModel(value, min, max, 1));
        sp.setFont(Theme.font(Font.BOLD, 14));
        sp.setPreferredSize(new Dimension(96, 40));
        sp.setMaximumSize(new Dimension(96, 40));
        return sp;
    }

    public static javax.swing.JCheckBox check(String text) {
        javax.swing.JCheckBox c = new javax.swing.JCheckBox(text);
        c.setFont(Theme.font(Font.BOLD, 13));
        c.setForeground(Theme.DARK);
        c.setOpaque(false);
        c.setIconTextGap(10);
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    /**
     * One setting on a row: its title and a short explanation on the start side, the control (and
     * its unit, e.g. "jours") on the end side.
     */
    public static JPanel settingRow(String title, String hint, JComponent control, String unit) {
        JPanel row = new JPanel(new BorderLayout(24, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel text = column();
        text.add(label(title, Theme.font(Font.BOLD, 13), Theme.DARK));
        text.add(Box.createVerticalStrut(2));
        text.add(label("<html><div" + I18n.htmlAlign() + " style='width:" + (330 * 3 / 4) + "px'>" + hint + "</div></html>",
                Theme.font(Font.PLAIN, 12), Theme.MUTED));
        row.add(text, BorderLayout.CENTER);
        JPanel end = new JPanel(new java.awt.GridBagLayout());      // the control centred vertically
        end.setOpaque(false);
        JPanel inner = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        inner.setOpaque(false);
        inner.add(control);
        if (unit != null) inner.add(label(unit, Theme.font(Font.PLAIN, 13), Theme.MUTED));
        end.add(inner);
        row.add(end, BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** A text area with a scroll bar, {@code height} pixels tall. */
    public static javax.swing.JScrollPane area(javax.swing.JTextArea a, int height) {
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setFont(Theme.BODY);
        a.setBackground(Theme.CREAM);
        a.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        javax.swing.JScrollPane sp = new javax.swing.JScrollPane(a);
        sp.setAlignmentX(Component.LEFT_ALIGNMENT);
        sp.setPreferredSize(new Dimension(100, height));
        sp.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return sp;
    }

    /** One line of a list (a closure, a holiday): main text, a grey line under it, an action at the end. */
    public static JPanel listRow(String main, String sub, javax.swing.JButton action) {
        JPanel row = new JPanel(new BorderLayout(16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 0, 10, 0)));
        JPanel text = column();
        text.add(label(main, Theme.font(Font.BOLD, 13), Theme.DARK));
        if (sub != null && !sub.isBlank()) {
            text.add(Box.createVerticalStrut(2));
            text.add(label(sub, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        }
        row.add(text, BorderLayout.CENTER);
        if (action != null) {
            JPanel end = new JPanel(new java.awt.GridBagLayout());
            end.setOpaque(false);
            end.add(action);
            row.add(end, BorderLayout.LINE_END);
        }
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** A button drawn like a link ("Supprimer"). */
    public static javax.swing.JButton link(String text) { return NotificationBell.link(text); }

    /** A grey explanation that wraps onto several lines instead of running past the card. */
    public static JLabel note(String text) {
        return label("<html><div" + I18n.htmlAlign() + " style='width:" + (440 * 3 / 4) + "px'>" + text + "</div></html>",
                Theme.font(Font.PLAIN, 12), Theme.MUTED);
    }

    /**
     * A text field for a phone number or an e-mail: always written left to right, even in Arabic
     * (otherwise "0661 23 45 67" shows as "67 45 23 0661"); in Arabic it stays aligned on the right.
     */
    public static javax.swing.JTextField latinField() {
        javax.swing.JTextField f = new javax.swing.JTextField() {
            @Override public void setComponentOrientation(java.awt.ComponentOrientation o) {
                super.setComponentOrientation(java.awt.ComponentOrientation.LEFT_TO_RIGHT);
            }
        };
        f.setHorizontalAlignment(I18n.rtl() ? javax.swing.JTextField.RIGHT : javax.swing.JTextField.LEFT);
        return f;
    }

    public static JLabel message() { return label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED); }

    public static void setMessage(JLabel l, String text, boolean error) {
        l.setText(text);
        l.setForeground(error ? Theme.ERROR : Theme.SUCCESS);
    }

    /** The "Sécurité" section, the same for everyone: current password, new password twice. */
    public static JPanel passwordForm(javax.swing.JPasswordField current, javax.swing.JPasswordField next,
                                      javax.swing.JPasswordField confirm, JLabel message, javax.swing.JButton button) {
        JPanel p = column();
        p.add(field(I18n.t("Mot de passe actuel"), current, null));
        p.add(Box.createVerticalStrut(14));
        p.add(twoColumns(field(I18n.t("Nouveau mot de passe"), next, I18n.t("8 caractères minimum")),
                field(I18n.t("Confirmer le nouveau mot de passe"), confirm, null)));
        p.add(Box.createVerticalStrut(10));
        p.add(note(I18n.t("8 caractères minimum, avec au moins une lettre et un chiffre.")));
        p.add(Box.createVerticalStrut(18));
        p.add(actions(message, button));
        return p;
    }

    /**
     * The "Sécurité" section: the password form, then, on a Mac with Touch ID, a switch to sign in with the
     * finger on this Mac. The state is read off the EDT; the row appears only where Touch ID exists.
     */
    public static JPanel security(User user, JPanel passwordForm) {
        JPanel p = column();
        p.add(passwordForm);
        JPanel touch = column();
        p.add(touch);
        new javax.swing.SwingWorker<Boolean, Void>() {          // null = no Touch ID on this computer
            @Override protected Boolean doInBackground() throws Exception {
                return TouchId.available() ? TouchId.isOn(user) : null;
            }
            @Override protected void done() {
                Boolean on;
                try {
                    on = get();
                } catch (Exception ex) {
                    return;
                }
                if (on == null) return;
                touch.add(Box.createVerticalStrut(22));
                touch.add(divider());
                touch.add(Box.createVerticalStrut(18));
                touch.add(touchIdRow(user, on));
                touch.revalidate();
            }
        }.execute();
        return p;
    }

    private static JPanel touchIdRow(User user, boolean initiallyOn) {
        JPanel box = column();
        JLabel message = new JLabel(" ");
        message.setFont(Theme.SMALL);
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        boolean[] on = {initiallyOn};
        javax.swing.JButton button = on[0] ? Buttons.secondary(I18n.t("Désactiver")) : Buttons.primary(I18n.t("Activer"));
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(button);
        Runnable[] wire = new Runnable[1];
        wire[0] = () -> {
            javax.swing.JButton b = (javax.swing.JButton) holder.getComponent(0);
            for (var l : b.getActionListeners()) b.removeActionListener(l);
            b.addActionListener(e -> {
                b.setEnabled(false);
                setMessage(message, on[0] ? " " : I18n.t("Posez votre doigt sur Touch ID…"), false);
                new javax.swing.SwingWorker<String, Void>() {
                    @Override protected String doInBackground() throws Exception {
                        if (on[0]) {
                            TouchId.disable(user);
                            return null;
                        }
                        TouchId.Outcome o = TouchId.enable(user);
                        if (o == TouchId.Outcome.CANCELLED) return "";
                        return TouchId.message(o);
                    }
                    @Override protected void done() {
                        String error;
                        try {
                            error = get();
                        } catch (Exception ex) {
                            ex.printStackTrace();
                            error = I18n.t("Connexion à la base de données impossible.");
                        }
                        if (error == null) {
                            on[0] = !on[0];
                            setMessage(message, on[0] ? I18n.t("Touch ID est activé sur ce Mac.") : I18n.t("Touch ID est désactivé sur ce Mac."), false);
                            holder.removeAll();
                            holder.add(on[0] ? Buttons.secondary(I18n.t("Désactiver")) : Buttons.primary(I18n.t("Activer")));
                            wire[0].run();
                            holder.revalidate();
                            holder.repaint();
                        } else {
                            setMessage(message, error.isEmpty() ? " " : error, !error.isEmpty());
                            b.setEnabled(true);
                        }
                    }
                }.execute();
            });
        };
        wire[0].run();
        box.add(settingRow(I18n.f("Touch ID sur ce Mac ({0})", TouchId.deviceName()),
                I18n.t("Connectez-vous en posant votre doigt sur Touch ID, sans taper votre mot de passe. Votre empreinte reste dans le Mac : RDV USTO ne la voit jamais. Changer votre mot de passe désactive Touch ID."),
                holder, null));
        box.add(Box.createVerticalStrut(8));
        box.add(message);
        return box;
    }

}
