package ui.auth;

import dao.UserDao;
import model.User;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.RtlBoxLayout;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;

/**
 * Shown at sign-in when the administrator has reset the password: the temporary password the person
 * received only lets them in once, here they choose their own (then nobody else knows it).
 */
final class NewPasswordDialog extends JDialog {
    private final User user;
    private final UserDao dao;
    private final JPasswordField first = new JPasswordField();
    private final JPasswordField second = new JPasswordField();
    private final JLabel error = new JLabel(" ");
    private final JButton save = Buttons.primary(I18n.t("Enregistrer et continuer"));
    private boolean saved;

    /** Opens the dialog and waits; true once the new password is saved, false if the person cancelled. */
    static boolean ask(JFrame owner, User user, UserDao dao) {
        NewPasswordDialog d = new NewPasswordDialog(owner, user, dao);
        d.setVisible(true);                                   // modal: returns when the dialog closes
        return d.saved;
    }

    private NewPasswordDialog(JFrame owner, User user, UserDao dao) {
        super(owner, I18n.t("Choisissez votre mot de passe"), true);
        this.user = user;
        this.dao = dao;
        JPanel p = new JPanel();
        p.setBackground(Theme.SURFACE);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(26, 30, 22, 30));
        p.add(label(I18n.t("Choisissez votre mot de passe"), Theme.font(Font.BOLD, 20), Theme.DARK));
        p.add(Box.createVerticalStrut(6));
        p.add(label("<html><div" + I18n.htmlAlign() + " style='width:300px'>"
                + I18n.f("Bonjour {0}, votre mot de passe a été réinitialisé par l'administration. Choisissez-en un nouveau que vous seul connaîtrez.", user.fullName())
                + "</div></html>", Theme.font(Font.PLAIN, 13), Theme.MUTED));
        p.add(Box.createVerticalStrut(18));
        p.add(field(I18n.t("Nouveau mot de passe"), first, I18n.t("8 caractères minimum")));
        p.add(Box.createVerticalStrut(12));
        p.add(field(I18n.t("Confirmer le nouveau mot de passe"), second, null));
        p.add(Box.createVerticalStrut(8));
        p.add(label(I18n.t("8 caractères minimum, avec au moins une lettre et un chiffre."), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        p.add(Box.createVerticalStrut(8));
        error.setFont(Theme.font(Font.PLAIN, 13));
        error.setForeground(Theme.ERROR);
        error.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(error);
        p.add(Box.createVerticalStrut(12));

        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        cancel.addActionListener(e -> dispose());
        save.addActionListener(e -> save());
        for (JButton b : new JButton[]{save, cancel}) b.setPreferredSize(new Dimension(b.getPreferredSize().width + 8, 42));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(cancel);
        buttons.add(save);
        p.add(buttons);

        setContentPane(p);
        getRootPane().setDefaultButton(save);
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void save() {
        String a = new String(first.getPassword()), b = new String(second.getPassword());
        if (a.length() < 8 || !a.matches(".*[A-Za-z].*") || !a.matches(".*\\d.*")) {
            error.setText(I18n.t("8 caractères minimum, avec une lettre et un chiffre."));
            return;
        }
        if (!a.equals(b)) {
            error.setText(I18n.t("Les deux nouveaux mots de passe ne correspondent pas."));
            return;
        }
        save.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                dao.setOwnPassword(user.id(), a);
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    saved = true;
                    dispose();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    save.setEnabled(true);
                    error.setText(I18n.t("L'enregistrement a échoué."));
                }
            }
        }.execute();
    }

    private static JPanel field(String title, JPasswordField input, String placeholder) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(label(title, Theme.font(Font.BOLD, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(6));
        if (placeholder != null) input.putClientProperty("JTextField.placeholderText", placeholder);
        input.putClientProperty("JTextField.padding", new Insets(0, 12, 0, 12));
        input.setBackground(Theme.CREAM);
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setPreferredSize(new Dimension(340, 42));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        input.getAccessibleContext().setAccessibleName(title);
        p.add(input);
        return p;
    }

    private static JLabel label(String text, Font f, java.awt.Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}
