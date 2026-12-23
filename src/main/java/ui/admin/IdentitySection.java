package ui.admin;

import dao.AuditDao;
import dao.BrandingDao;
import model.Branding;
import model.User;
import ui.common.AccountPage;
import ui.common.Brand;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.LogoImages;
import ui.common.RoundedPanel;
import ui.common.Theme;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Color;
import java.awt.ComponentOrientation;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * "Identité" in the administrator's settings: the university's short name, its full name (French, Arabic,
 * English) and its logo, shown on every screen. A new logo loses its flat background automatically (a white
 * box would show in dark mode); the preview shows it on a light and on a dark background before saving.
 */
final class IdentitySection {
    private static final int MAX_LOGO_BYTES = 4 * 1024 * 1024;

    private final User admin;
    private final JTextField shortName = new JTextField();
    private final JTextField fullName = new JTextField();
    private final JTextField fullNameAr = new JTextField();
    private final JTextField fullNameEn = new JTextField();
    private final JCheckBox removeBackground = AccountPage.check(I18n.t("Retirer le fond automatiquement (conseillé)"));
    private final JButton choose = Buttons.secondary(I18n.t("Choisir un logo…"));
    private final JButton original = Buttons.secondary(I18n.t("Logo d'origine"));
    private final JButton save = Buttons.primary(I18n.t("Enregistrer l'identité"));
    private final JLabel msg = AccountPage.message();
    private final Preview light = new Preview(false), dark = new Preview(true);

    private BufferedImage picked;          // the file chosen, as read
    private BufferedImage shown;           // what will be saved (background removed or not)
    private boolean logoChanged, backToOriginal;

    IdentitySection(User admin) {
        this.admin = admin;
        removeBackground.setSelected(true);
        removeBackground.addActionListener(e -> process());
        choose.addActionListener(e -> chooseFile());
        original.addActionListener(e -> {
            picked = null;
            logoChanged = true;
            backToOriginal = true;
            shown = shippedLogo();
            refreshPreview();
            AccountPage.setMessage(msg, I18n.t("Le logo d'origine sera rétabli à l'enregistrement."), false);
        });
        save.addActionListener(e -> save());
        fullNameAr.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        fullNameAr.setFont(Theme.arabicFont(Font.PLAIN, 15));
        Branding b = Brand.current();
        shortName.setText(b.shortName());
        fullName.setText(b.fullName());
        fullNameAr.setText(b.fullNameAr() == null ? "" : b.fullNameAr());
        fullNameEn.setText(b.fullNameEn() == null ? "" : b.fullNameEn());
        shown = Brand.logoImage();
        refreshPreview();
    }

    JComponent body() {
        JPanel p = AccountPage.column();
        p.add(AccountPage.label(I18n.t("Logo"), Theme.font(Font.BOLD, 14), Theme.DARK));
        p.add(Box.createVerticalStrut(8));
        JPanel previews = new JPanel(new GridLayout(1, 2, 14, 0));
        previews.setOpaque(false);
        previews.add(labeled(light, I18n.t("Thème clair")));
        previews.add(labeled(dark, I18n.t("Thème sombre")));
        previews.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        previews.setMaximumSize(new Dimension(420, 190));
        p.add(previews);
        p.add(Box.createVerticalStrut(12));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        for (JButton b : new JButton[]{choose, original}) b.setPreferredSize(new Dimension(b.getPreferredSize().width + 12, 40));
        buttons.add(choose);
        buttons.add(Box.createHorizontalStrut(10));
        buttons.add(original);
        p.add(buttons);
        p.add(Box.createVerticalStrut(8));
        p.add(removeBackground);
        p.add(AccountPage.note(I18n.t("PNG, JPG ou GIF, 4 Mo maximum. Un logo sur fond blanc (ou d'une seule couleur) perd ce fond : il ne fait plus de carré blanc en thème sombre. Un PNG déjà transparent est gardé tel quel.")));
        p.add(Box.createVerticalStrut(20));
        p.add(AccountPage.divider());
        p.add(Box.createVerticalStrut(20));
        p.add(AccountPage.twoColumns(AccountPage.field(I18n.t("Sigle *"), shortName, "USTO-MB"),
                AccountPage.field(I18n.t("Nom complet (français) *"), fullName, I18n.t("Ex. Université des Sciences et de la Technologie d'Oran"))));
        p.add(Box.createVerticalStrut(12));
        p.add(AccountPage.twoColumns(AccountPage.field(I18n.t("Nom en arabe"), fullNameAr, "جامعة …"),
                AccountPage.field(I18n.t("Nom en anglais"), fullNameEn, "University of …")));
        p.add(Box.createVerticalStrut(6));
        p.add(AccountPage.note(I18n.t("Le sigle s'affiche dans la barre du haut et le titre des fenêtres ; le nom complet sous le sigle, en bas de l'écran et sur l'écran de connexion. Sans traduction, le nom français est affiché.")));
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.actions(msg, save));
        return p;
    }

    private static JPanel labeled(JComponent c, String text) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new javax.swing.BoxLayout(p, javax.swing.BoxLayout.Y_AXIS));
        c.setAlignmentX(JComponent.CENTER_ALIGNMENT);
        JLabel l = AccountPage.label(text, Theme.font(Font.PLAIN, 12), Theme.MUTED);
        l.setAlignmentX(JComponent.CENTER_ALIGNMENT);
        p.add(c);
        p.add(Box.createVerticalStrut(6));
        p.add(l);
        return p;
    }

    // =====================================================================
    // Logo
    // =====================================================================
    private void chooseFile() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(I18n.t("Choisir le logo de l'université"));
        fc.setFileFilter(new FileNameExtensionFilter(I18n.t("Images (PNG, JPG, GIF)"), "png", "jpg", "jpeg", "gif"));
        if (fc.showOpenDialog(SwingUtilities.getWindowAncestor(save)) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (f.length() > MAX_LOGO_BYTES) {
            AccountPage.setMessage(msg, I18n.t("Ce fichier dépasse 4 Mo : choisissez une image plus légère."), true);
            return;
        }
        try {
            BufferedImage img = ImageIO.read(f);
            if (img == null) {
                AccountPage.setMessage(msg, I18n.t("Ce fichier n'est pas une image lisible."), true);
                return;
            }
            picked = img;
            backToOriginal = false;
            logoChanged = true;
            process();
            AccountPage.setMessage(msg, I18n.t("Aperçu prêt : cliquez sur « Enregistrer l'identité » pour l'appliquer."), false);
        } catch (Exception ex) {
            AccountPage.setMessage(msg, I18n.t("Ce fichier n'est pas une image lisible."), true);
        }
    }

    /** The chosen picture with or without its background, as the box says. */
    private void process() {
        if (picked == null) return;
        shown = removeBackground.isSelected() ? LogoImages.removeBackground(picked) : LogoImages.square(LogoImages.argb(picked));
        refreshPreview();
    }

    private static BufferedImage shippedLogo() {
        try {
            java.net.URL url = IdentitySection.class.getResource("/images/logo-usto.png");
            return url == null ? null : LogoImages.removeBackground(ImageIO.read(url));
        } catch (Exception ex) {
            return null;
        }
    }

    private void refreshPreview() {
        light.image = shown;
        dark.image = shown;
        light.repaint();
        dark.repaint();
    }

    // =====================================================================
    // Save
    // =====================================================================
    private void save() {
        String s = shortName.getText().strip(), f = fullName.getText().strip();
        String ar = fullNameAr.getText().strip(), en = fullNameEn.getText().strip();
        if (s.length() < 2 || s.length() > 40) {
            AccountPage.setMessage(msg, I18n.t("Le sigle doit contenir entre 2 et 40 caractères."), true);
            return;
        }
        if (f.length() < 3 || f.length() > 150 || ar.length() > 150 || en.length() > 150) {
            AccountPage.setMessage(msg, I18n.t("Le nom complet doit contenir entre 3 et 150 caractères."), true);
            return;
        }
        boolean changeLogo = logoChanged;
        boolean reset = backToOriginal;
        BufferedImage logo = shown;
        save.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                BrandingDao dao = new BrandingDao();
                dao.saveNames(s, f, ar, en);
                if (changeLogo) dao.saveLogo(reset || logo == null ? null : LogoImages.png(logo, 512));
                try {
                    new AuditDao().log(admin.id(), "Identité de l'université modifiée : " + s + " – " + f + (changeLogo ? " (nouveau logo)" : ""));
                } catch (Exception ignored) {
                    // the audit is optional
                }
                Brand.reload();
                Brand.logoImage();                                // read the new logo now, off the interface thread
                return null;
            }
            @Override protected void done() {
                save.setEnabled(true);
                try {
                    get();
                    logoChanged = false;
                    AccountPage.setMessage(msg, I18n.t("Identité enregistrée : elle s'affiche sur tous les écrans."), false);
                    // the top bar, the footer and the title show the new name and logo at once
                    javax.swing.Timer later = new javax.swing.Timer(900, e -> I18n.reloadWindow());
                    later.setRepeats(false);
                    later.start();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    AccountPage.setMessage(msg, I18n.t("L'enregistrement a échoué. Vérifiez que database/branding.sql a été exécuté."), true);
                }
            }
        }.execute();
    }

    /** The logo on a light or a dark square, as it will look in each theme. */
    private static final class Preview extends RoundedPanel {
        private final boolean darkBg;
        BufferedImage image;

        Preview(boolean darkBg) {
            super(14, darkBg ? new Color(0x1B1512) : new Color(0xFBF7F2), Theme.BORDER);
            this.darkBg = darkBg;
            setPreferredSize(new Dimension(200, 160));
            setMaximumSize(new Dimension(200, 160));
            getAccessibleContext().setAccessibleName(darkBg ? I18n.t("Aperçu du logo en thème sombre") : I18n.t("Aperçu du logo en thème clair"));
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (image == null) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            int size = Math.min(getWidth(), getHeight()) - 36;
            g2.drawImage(LogoImages.scale(image, size), (getWidth() - size) / 2, (getHeight() - size) / 2, null);
            g2.dispose();
        }
    }
}
