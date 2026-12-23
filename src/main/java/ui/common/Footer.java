package ui.common;

import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

public class Footer extends JPanel {

    public Footer() {
        setLayout(new BorderLayout());
        setBackground(Theme.CREAM);                          // part of the page, like a web page's small print
        setPreferredSize(new Dimension(100, 52));
        setBorder(BorderFactory.createEmptyBorder(0, 40, 4, 32));

        JPanel left = new JPanel(new GridBagLayout());
        left.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        left.add(label(Brand.fullName(), Theme.MUTED, Font.PLAIN), g);   // the logo is at the top of the menu
        add(left, BorderLayout.LINE_START);

        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        String[] links = {I18n.t("Sur mon téléphone"), I18n.t("Confidentialité"), I18n.t("Accessibilité")};
        for (int i = 0; i < links.length; i++) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = i;
            c.insets = new Insets(0, i == 0 ? 0 : 24, 0, 0);
            JLabel l = label(links[i], i == 0 ? Theme.ACCENT : Theme.MUTED, i == 0 ? Font.BOLD : Font.PLAIN);
            if (i == 0) {                                    // opens the phone version's address and QR code
                l.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                l.setToolTipText(I18n.t("Utiliser sur mon téléphone"));
                l.addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override public void mouseClicked(java.awt.event.MouseEvent e) { PhoneAccess.show(l); }
                });
            }
            right.add(l, c);
        }
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = links.length;
        c.insets = new Insets(0, 20, 0, 0);
        right.add(new LanguageSwitch(true), c);             // Français · English · العربية
        add(right, BorderLayout.LINE_END);
    }

    private static JLabel label(String s, Color c, int style) {
        JLabel l = new JLabel(s);
        l.setFont(Theme.font(style, 12));
        l.setForeground(c);
        return l;
    }
}
