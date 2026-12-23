package ui.common;

import dao.UserDao;
import model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.EnumMap;
import java.util.Map;

/**
 * Two parts shared by the three account pages ({@link AccountPage}): the profile photo (change /
 * remove) for the "Profil" section, and the "Apparence" section (Clair / Sombre, accent colour,
 * language). A new theme is applied at once to the whole window and saved for the user's next login.
 */
public class ProfileAppearancePanel {
    private final UserDao dao = new UserDao();
    private final User user;

    private final JButton change = Buttons.secondary(I18n.t("Changer la photo"));
    private final JButton remove = NotificationBell.link(I18n.t("Supprimer la photo"));
    private final JLabel photoMessage = message();
    private final JLabel lookMessage = message();
    private final Map<Theme.Mode, JToggleButton> modeButtons = new EnumMap<>(Theme.Mode.class);
    private final Map<Theme.Accent, JToggleButton> accentButtons = new EnumMap<>(Theme.Accent.class);

    public ProfileAppearancePanel(User user) {
        this.user = user;
        refreshRemove();
        Avatars.load(java.util.List.of(user.id()), this::refreshRemove);   // "Supprimer" only when there is a photo
    }

    // =====================================================================
    // Photo
    // =====================================================================
    /** Photo, "Changer la photo", "Supprimer", and the rules, on one row. */
    public JComponent photo() {
        JPanel card = AccountPage.column();
        JPanel row = new JPanel(new BorderLayout(18, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(new AvatarView(user.id(), user.fullName(), 72).withRing(), BorderLayout.LINE_START);

        JPanel side = AccountPage.column();
        side.add(label(I18n.t("Photo de profil"), Theme.font(Font.BOLD, 14), Theme.DARK));
        side.add(Box.createVerticalStrut(2));
        side.add(AccountPage.note(I18n.t("Visible dans la barre du haut et par les services avec qui vous avez rendez-vous.")));
        side.add(Box.createVerticalStrut(10));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        change.setPreferredSize(new Dimension(change.getPreferredSize().width + 8, 38));
        buttons.add(change);
        buttons.add(Box.createHorizontalStrut(14));
        buttons.add(remove);
        buttons.add(Box.createHorizontalStrut(14));
        buttons.add(label(I18n.t("JPG, PNG ou GIF, 10 Mo maximum."), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, buttons.getPreferredSize().height));
        side.add(buttons);
        row.add(side, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        card.add(row);
        card.add(Box.createVerticalStrut(8));
        card.add(photoMessage);

        change.addActionListener(e -> choosePhoto());
        remove.addActionListener(e -> savePhoto(null, null));
        return card;
    }

    private void refreshRemove() { remove.setEnabled(Avatars.get(user.id()) != null); }

    private void choosePhoto() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18n.t("Choisir une photo de profil"));
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setFileFilter(new FileNameExtensionFilter(I18n.t("Images (JPG, PNG, GIF, BMP)"), "jpg", "jpeg", "png", "gif", "bmp"));
        if (chooser.showOpenDialog(change) != JFileChooser.APPROVE_OPTION) return;
        File file = chooser.getSelectedFile();
        setMessage(photoMessage, I18n.t("Préparation de la photo…"), false);
        change.setEnabled(false);
        new SwingWorker<byte[], Void>() {
            @Override protected byte[] doInBackground() throws Exception { return Avatars.prepare(file); }
            @Override protected void done() {
                change.setEnabled(true);
                try {
                    byte[] png = get();
                    savePhoto(png, Avatars.decode(png));
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    setMessage(photoMessage, cause instanceof java.io.IOException && cause.getMessage() != null
                            ? cause.getMessage() : I18n.t("Impossible de lire cette image."), true);
                }
            }
        }.execute();
    }

    /** png null = remove the photo. */
    private void savePhoto(byte[] png, BufferedImage img) {
        change.setEnabled(false);
        remove.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                dao.saveAvatar(user.id(), png);
                return null;
            }
            @Override protected void done() {
                change.setEnabled(true);
                try {
                    get();
                    Avatars.replace(user.id(), img);
                    setMessage(photoMessage, png == null ? I18n.t("Photo supprimée : vos initiales sont affichées.") : I18n.t("Photo enregistrée."), false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(photoMessage, I18n.t("L'enregistrement a échoué. Vérifiez la connexion à la base de données."), true);
                }
                refreshRemove();
            }
        }.execute();
    }

    // =====================================================================
    // Appearance
    // =====================================================================
    /** The "Apparence" section: Clair / Sombre, accent colour, language. */
    public JComponent appearance() {
        JPanel card = AccountPage.column();
        card.add(label(I18n.t("Mode"), Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        JPanel modes = new JPanel(new GridLayout(1, 2, 8, 0));
        modes.setOpaque(false);
        modes.setAlignmentX(Component.LEFT_ALIGNMENT);
        ButtonGroup modeGroup = new ButtonGroup();
        for (Theme.Mode m : Theme.Mode.values()) {
            JToggleButton b = new SegmentButton(m.label(), m == Theme.Mode.DARK);
            b.setSelected(Theme.mode() == m);
            b.addActionListener(e -> choose(m, Theme.accent()));
            modeGroup.add(b);
            modeButtons.put(m, b);
            modes.add(b);
        }
        modes.setMaximumSize(new Dimension(320, 44));
        card.add(modes);
        card.add(Box.createVerticalStrut(18));

        card.add(label(I18n.t("Couleur d'accent"), Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        JPanel swatches = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        swatches.setOpaque(false);
        swatches.setAlignmentX(Component.LEFT_ALIGNMENT);
        ButtonGroup accentGroup = new ButtonGroup();
        for (Theme.Accent a : Theme.Accent.values()) {
            JToggleButton b = new SwatchButton(a);
            b.setSelected(Theme.accent() == a);
            b.addActionListener(e -> choose(Theme.mode(), a));
            accentGroup.add(b);
            accentButtons.put(a, b);
            swatches.add(b);
            swatches.add(Box.createHorizontalStrut(10));
        }
        card.add(swatches);
        card.add(Box.createVerticalStrut(18));

        // language: the window is rebuilt in the chosen language, and the choice is saved for this account
        card.add(label(I18n.t("Langue"), Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        LanguageSwitch languages = new LanguageSwitch(false);
        languages.setAlignmentX(Component.LEFT_ALIGNMENT);
        languages.setMaximumSize(languages.getPreferredSize());
        card.add(languages);
        card.add(Box.createVerticalStrut(18));

        // motion: on this computer; by default it follows the Mac's "Reduce motion" accessibility setting
        javax.swing.JCheckBox calm = AccountPage.check(I18n.t("Réduire les animations"));
        calm.setSelected(Motion.reduced());
        calm.addActionListener(e -> Motion.setReduced(calm.isSelected() == Motion.systemReduced() ? null : calm.isSelected()));
        card.add(calm);
        card.add(AccountPage.note(I18n.t("Les éléments ne glissent plus et ne rebondissent plus : ils apparaissent simplement. Par défaut, suit le réglage « Réduire les animations » de l'ordinateur.")));
        card.add(Box.createVerticalStrut(12));
        card.add(lookMessage);
        return card;
    }

    private void choose(Theme.Mode m, Theme.Accent a) {
        if (m == Theme.mode() && a == Theme.accent()) return;
        Theme.apply(m, a);
        Theme.rememberLocally();
        modeButtons.get(m).setSelected(true);
        accentButtons.get(a).setSelected(true);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                dao.saveAppearance(user.id(), m.name(), a.name());
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    setMessage(lookMessage, I18n.t("Apparence enregistrée : ") + m.label() + " · " + a.label() + ".", false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(lookMessage, I18n.t("Appliquée, mais pas enregistrée (base de données indisponible)."), true);
                }
            }
        }.execute();
    }

    /** "Clair" / "Sombre": a toggle drawn like a segment, with a small sun or moon. */
    private static class SegmentButton extends JToggleButton {
        private final boolean moon;

        SegmentButton(String text, boolean moon) {
            super(text);
            this.moon = moon;
            setFont(Theme.font(Font.BOLD, 13));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setHorizontalAlignment(SwingConstants.CENTER);
            setIconTextGap(8);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(150, 42));
            getAccessibleContext().setAccessibleName(I18n.t("Mode ") + text);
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
            boolean on = isSelected();
            g2.setColor(on ? Theme.PRIMARY : getModel().isRollover() ? Theme.HOVER : Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 12, 12);
            g2.setColor(isFocusOwner() ? Theme.ACCENT : on ? Theme.PRIMARY : Theme.BORDER);
            g2.setStroke(new BasicStroke(isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, 12, 12);

            Color ink = on ? Color.WHITE : Theme.DARK;
            g2.setFont(getFont());
            java.awt.FontMetrics fm = g2.getFontMetrics();
            int textW = fm.stringWidth(getText());
            int x = (w - textW - 22) / 2, cy = h / 2;
            g2.setColor(ink);
            if (moon) {                                   // crescent
                g2.fillOval(x, cy - 7, 14, 14);
                g2.setColor(on ? Theme.PRIMARY : getModel().isRollover() ? Theme.HOVER : Theme.SURFACE);
                g2.fillOval(x + 5, cy - 10, 14, 14);
            } else {                                      // sun
                g2.fillOval(x + 3, cy - 4, 8, 8);
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 0; i < 8; i++) {
                    double t = Math.PI / 4 * i;
                    g2.drawLine((int) (x + 7 + Math.cos(t) * 6), (int) (cy + Math.sin(t) * 6),
                            (int) (x + 7 + Math.cos(t) * 8.5), (int) (cy + Math.sin(t) * 8.5));
                }
            }
            g2.setColor(ink);
            g2.drawString(getText(), x + 22, Theme.baseline(fm, h));
            g2.dispose();
        }
    }

    /** One accent colour: a disc with its name under it; a ring and a tick when chosen. */
    private static class SwatchButton extends JToggleButton {
        private final Theme.Accent accent;

        SwatchButton(Theme.Accent accent) {
            this.accent = accent;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(66, 64));
            setToolTipText(accent.label());
            getAccessibleContext().setAccessibleName(I18n.t("Couleur ") + accent.label());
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
            int w = getWidth(), d = 34, x = (w - d) / 2, y = 4;
            if (isSelected() || isFocusOwner() || getModel().isRollover()) {
                g2.setColor(isSelected() ? Theme.DARK : Theme.BORDER);
                g2.setStroke(new BasicStroke(isFocusOwner() ? 2.5f : 2f));
                g2.drawOval(x - 4, y - 4 + 4, d + 8, d + 8);
            }
            g2.setColor(accent.swatch());
            g2.fillOval(x, y + 4, d, d);
            if (isSelected()) {                           // white tick
                Path2D tick = new Path2D.Float();
                tick.moveTo(x + 10, y + 4 + 18);
                tick.lineTo(x + 15, y + 4 + 23);
                tick.lineTo(x + 25, y + 4 + 12);
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(tick);
            }
            g2.setFont(Theme.font(isSelected() ? Font.BOLD : Font.PLAIN, 11));
            java.awt.FontMetrics fm = g2.getFontMetrics();
            g2.setColor(isSelected() ? Theme.DARK : Theme.MUTED);
            g2.drawString(accent.label(), (w - fm.stringWidth(accent.label())) / 2, getHeight() - 4);
            g2.dispose();
        }
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static JLabel message() { return label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED); }

    private static void setMessage(JLabel l, String text, boolean error) {
        l.setText(text);
        l.setForeground(error ? Theme.ERROR : Theme.SUCCESS);
    }
}
