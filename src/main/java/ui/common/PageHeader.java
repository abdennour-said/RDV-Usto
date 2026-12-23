package ui.common;

import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;

public class PageHeader extends JPanel {

    public PageHeader(String breadcrumb, String title, String subtitle) {
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setAlignmentX(Component.LEFT_ALIGNMENT);
        // a large title and a grey line under it, as in USTO-Pay; the menu already says where you are, so the
        // breadcrumb is no longer drawn (a screen reader still hears it with the title)
        JLabel big = label(title, Theme.font(Font.BOLD, 32), Theme.DARK);
        if (breadcrumb != null && !breadcrumb.isBlank()) big.getAccessibleContext().setAccessibleDescription(breadcrumb);
        add(big);
        add(javax.swing.Box.createVerticalStrut(4));
        add(label(subtitle, Theme.font(Font.PLAIN, 15), Theme.MUTED));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
        setMinimumSize(getPreferredSize());
    }

    private static JLabel label(String s, Font f, Color c) {
        JLabel l = new JLabel(s);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}