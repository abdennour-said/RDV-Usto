package ui.common;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * "Nothing here yet", the USTO-Pay way: a white card with the page's icon in a tinted circle, a short title
 * and one line of help under it, centred. Used instead of a lone grey sentence on an empty page.
 */
public final class EmptyState {
    private EmptyState() {}

    public static RoundedPanel card(String iconKey, String title, String help) {
        RoundedPanel card = new RoundedPanel(20, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(34, 32, 36, 32));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JComponent badge = new JComponent() {
            private final NavIcon icon = new NavIcon(iconKey, 26);
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.PEACH);
                g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                icon.setColor(Theme.PRIMARY_TEXT);
                icon.paintIcon(this, g2, (getWidth() - 26) / 2, (getHeight() - 26) / 2);
                g2.dispose();
            }
        };
        Dimension d = new Dimension(60, 60);
        badge.setPreferredSize(d);
        badge.setMaximumSize(d);
        badge.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.add(badge);
        card.add(Box.createVerticalStrut(16));
        card.add(centred(title, Theme.font(Font.BOLD, 18), Theme.DARK, 0));
        if (help != null && !help.isBlank()) {
            card.add(Box.createVerticalStrut(6));
            card.add(centred(help, Theme.font(Font.PLAIN, 14), Theme.MUTED, 460));
        }
        card.getAccessibleContext().setAccessibleName(title);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private static JLabel centred(String text, Font f, Color c, int wrap) {
        JLabel l = new JLabel(wrap > 0 ? "<html><div style='text-align:center;width:" + wrap + "px'>" + text + "</div></html>" : text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        l.setHorizontalAlignment(JLabel.CENTER);
        return l;
    }
}
