package ui.admin;

import model.Translations;
import ui.common.I18n;
import ui.common.RtlBoxLayout;
import ui.common.Theme;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.ComponentOrientation;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;

/**
 * "Traductions (facultatif)": the Arabic and English versions of a service's (or a department's) name,
 * description and place, side by side. An empty field means "show the French text" in that language.
 * The Arabic fields are written right to left in the Arabic font, the English ones left to right.
 */
final class TranslationFields extends JPanel {
    private final JTextField nameAr = arabic(), nameEn = english();
    private final JTextField descriptionAr = arabic(), descriptionEn = english();
    private final JTextField placeAr = arabic(), placeEn = english();
    private final boolean withPlace;

    /** @param withPlace true for a service (it has a place), false for a department */
    TranslationFields(boolean withPlace) {
        this.withPlace = withPlace;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel hint = new JLabel(I18n.t("<html>Ce que voient les étudiants qui utilisent l'application en arabe ou en anglais. "
                + "Un champ vide : le texte français est affiché.</html>"));
        hint.setFont(Theme.font(Font.PLAIN, 12));
        hint.setForeground(Theme.MUTED);
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(hint);
        add(Box.createVerticalStrut(12));
        add(row(I18n.t("Nom en arabe"), nameAr, I18n.t("Nom en anglais"), nameEn));
        add(Box.createVerticalStrut(12));
        add(row(I18n.t("Description en arabe"), descriptionAr, I18n.t("Description en anglais"), descriptionEn));
        if (withPlace) {
            add(Box.createVerticalStrut(12));
            add(row(I18n.t("Lieu en arabe"), placeAr, I18n.t("Lieu en anglais"), placeEn));
        }
        setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
    }

    void set(Translations t) {
        nameAr.setText(orEmpty(t.nameAr()));
        nameEn.setText(orEmpty(t.nameEn()));
        descriptionAr.setText(orEmpty(t.descriptionAr()));
        descriptionEn.setText(orEmpty(t.descriptionEn()));
        placeAr.setText(orEmpty(t.locationAr()));
        placeEn.setText(orEmpty(t.locationEn()));
        for (JTextField f : new JTextField[]{nameAr, nameEn, descriptionAr, descriptionEn, placeAr, placeEn}) f.setCaretPosition(0);   // show the start
    }

    Translations get() {
        return new Translations(nameAr.getText(), nameEn.getText(), descriptionAr.getText(), descriptionEn.getText(),
                withPlace ? placeAr.getText() : null, withPlace ? placeEn.getText() : null);
    }

    /** What is wrong with the fields (too long for the database), or null. */
    String problem() {
        if (nameAr.getText().strip().length() > 100 || nameEn.getText().strip().length() > 100)
            return I18n.t("Un nom traduit est trop long (100 caractères maximum).");
        if (descriptionAr.getText().strip().length() > 255 || descriptionEn.getText().strip().length() > 255)
            return I18n.t("Une description traduite est trop longue (255 caractères maximum).");
        if (placeAr.getText().strip().length() > 150 || placeEn.getText().strip().length() > 150)
            return I18n.t("Un lieu traduit est trop long (150 caractères maximum).");
        return null;
    }

    private static JPanel row(String titleA, JTextField a, String titleB, JTextField b) {
        JPanel p = new JPanel(new GridLayout(1, 2, 14, 0));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(labeled(titleA, a));
        p.add(labeled(titleB, b));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    private static JPanel labeled(String title, JComponent input) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        JLabel l = new JLabel(title);
        l.setFont(Theme.font(Font.BOLD, 13));
        l.setForeground(Theme.DARK);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(l);
        p.add(Box.createVerticalStrut(6));
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setPreferredSize(new Dimension(100, 42));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        input.getAccessibleContext().setAccessibleName(title);
        p.add(input);
        return p;
    }

    private static JTextField arabic() {
        JTextField f = base();
        f.setFont(Theme.arabicFont(Font.PLAIN, 15));
        f.putClientProperty("JTextField.placeholderText", "‏" + "مثال: المكتبة الجامعية");
        f.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        // stays right to left even when the interface is in French or English
        f.addPropertyChangeListener("componentOrientation", e -> {
            if (f.getComponentOrientation().isLeftToRight()) f.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        });
        return f;
    }

    private static JTextField english() {
        JTextField f = base();
        f.setFont(Theme.font(Font.PLAIN, 14));
        f.putClientProperty("JTextField.placeholderText", "e.g. University library");
        // stays left to right even when the interface is in Arabic
        f.addPropertyChangeListener("componentOrientation", e -> {
            if (!f.getComponentOrientation().isLeftToRight()) f.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
        });
        return f;
    }

    private static JTextField base() {
        JTextField f = new JTextField();
        f.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        f.setBackground(Theme.CREAM);
        return f;
    }

    private static String orEmpty(String s) { return s == null ? "" : s; }
}
