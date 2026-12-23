package ui.common;

import model.Role;
import model.User;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

public class TopBar extends JPanel {

    public TopBar(User user) {
        this(user, null);
    }

    /** With a notification center, a bell with the unread count sits left of the user chip. */
    public TopBar(User user, NotificationCenter notifications) {
        this(user, notifications, false);
    }

    /**
     * @param slim the window's menu already shows the logo and the person (USTO-Pay layout): the bar is then
     *             only a thin row on the page's background with the guide and the bell
     */
    public TopBar(User user, NotificationCenter notifications, boolean slim) {
        setLayout(new BorderLayout());
        setBackground(slim ? Theme.CREAM : Theme.SURFACE);
        setPreferredSize(new Dimension(100, slim ? 60 : 80));   // room for the 44 px round buttons
        // no hard line under the bar: the page shows a soft edge under it once it is scrolled (see ScrollPage)
        setBorder(BorderFactory.createEmptyBorder(slim ? 8 : 0, 32, 0, 28));

        if (!slim) add(brand(), BorderLayout.LINE_START);

        JPanel right = new JPanel(new GridBagLayout()); // keeps the chip centered vertically
        right.setOpaque(false);
        GridBagConstraints gg = new GridBagConstraints();
        gg.insets = new Insets(0, 0, 0, 4);
        right.add(new GuideButton(), gg);               // "?": replays the guide (hidden when the window has none)
        if (notifications != null) {
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(0, 0, 0, 16);
            right.add(new NotificationBell(notifications), g);
        }
        // the chip opens the user's own page (Mon compte / Paramètres) when there is a window to navigate in
        if (!slim) right.add(notifications != null ? new ProfileChip(user, notifications) : userChip(user));
        add(right, BorderLayout.LINE_END);
    }

    /**
     * The photo + name chip as a real button: click (or Tab then Space/Enter) opens "Mon compte" or
     * "Paramètres". It darkens a little under the mouse and shows a focus ring for keyboard users.
     */
    private static final class ProfileChip extends JButton {
        ProfileChip(User u, NotificationCenter center) {
            setLayout(new GridBagLayout());
            setBorder(BorderFactory.createEmptyBorder(7, 8, 7, 20));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String page = center.profileKey().equals("account") ? I18n.t("Mon compte") : I18n.t("Paramètres");
            setToolTipText(page);
            getAccessibleContext().setAccessibleName(u.fullName() + I18n.t(", ouvrir ") + page);

            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.insets = new Insets(0, 0, 0, 10);
            add(new AvatarView(u.id(), u.fullName(), 36, Theme.PRIMARY, Color.WHITE), g);
            JPanel texts = new JPanel();
            texts.setOpaque(false);
            texts.setLayout(new RtlBoxLayout(texts, BoxLayout.Y_AXIS));
            texts.add(text(u.fullName().toUpperCase(), Theme.font(Font.BOLD, 12), Theme.DARK));
            texts.add(text(roleLabel(u.role()), Theme.font(Font.PLAIN, 11), Theme.ACCENT));
            g = new GridBagConstraints();
            g.gridx = 1;
            add(texts, g);

            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            addActionListener(e -> center.openProfile());
        }

        // a JButton normally sizes itself from its text; this one follows the photo and the name inside
        @Override public Dimension getPreferredSize() { return getLayout().preferredLayoutSize(this); }
        @Override public Dimension getMinimumSize() { return getPreferredSize(); }
        @Override public Dimension getMaximumSize() { return getPreferredSize(); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean hot = getModel().isRollover() || getModel().isPressed();
            g2.setColor(hot ? Theme.WARM_BORDER : Theme.PEACH);               // a step darker under the mouse
            g2.fillRoundRect(0, 0, w - 1, h - 1, 26, 26);
            g2.setColor(isFocusOwner() ? Theme.ACCENT : Theme.WARM_BORDER);
            g2.setStroke(new BasicStroke(isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, 26, 26);
            g2.dispose();
        }
    }

    public static String roleLabel(Role r) {
        return switch (r) {
            case STUDENT -> I18n.t("Étudiant");
            case MANAGER -> I18n.t("Responsable de service");
            case DEPT_MANAGER -> I18n.t("Responsable de département");
            case ADMIN   -> I18n.t("Super administrateur");
            case SUPPORT -> I18n.t("Support");
        };
    }

    private JPanel brand() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        javax.swing.Icon logo = Assets.logo(48);
        if (logo != null) {
            g.gridx = 0;
            g.insets = new Insets(0, 0, 0, 12);
            p.add(new JLabel(logo), g);
        }
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new RtlBoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(text(Brand.shortName(), Theme.font(Font.BOLD, 18), Theme.DARK));
        titles.add(text(Brand.fullNameCaps(), Theme.font(Font.PLAIN, 10), Theme.ACCENT));
        g = new GridBagConstraints();
        g.gridx = 1;
        p.add(titles, g);
        return p;
    }

    private RoundedPanel userChip(User u) {
        RoundedPanel chip = new RoundedPanel(26, Theme.PEACH, Theme.WARM_BORDER);
        chip.setLayout(new GridBagLayout());
        chip.setBorder(BorderFactory.createEmptyBorder(7, 8, 7, 20));

        // the user's photo, or their initials on the primary colour
        JComponent avatar = new AvatarView(u.id(), u.fullName(), 36, Theme.PRIMARY, Color.WHITE);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new RtlBoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(text(u.fullName().toUpperCase(), Theme.font(Font.BOLD, 12), Theme.DARK));
        texts.add(text(roleLabel(u.role()), Theme.font(Font.PLAIN, 11), Theme.ACCENT));

        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.insets = new Insets(0, 0, 0, 10);
        chip.add(avatar, g);
        g = new GridBagConstraints();
        g.gridx = 1;
        chip.add(texts, g);
        return chip;
    }

    private static JLabel text(String s, Font f, Color c) {
        JLabel l = new JLabel(s);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}