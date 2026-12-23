package ui.common;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.function.IntConsumer;

/** "Tous | Actifs | Inactifs": a grey track with the chosen option on a white pill. One choice at a time. */
public final class Segmented extends JPanel {
    private final JButton[] buttons;
    private int selected;

    public Segmented(String[] names, int selected, IntConsumer onChange) {
        this.selected = selected;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.LINE_AXIS));
        setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
        buttons = new JButton[names.length];
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            JButton b = new JButton(names[i]);
            b.setFont(Theme.font(Font.BOLD, 13));
            b.setFocusPainted(false);
            b.putClientProperty("FlatLaf.style", "arc: 9; borderWidth: 0; focusWidth: 0");
            b.setPreferredSize(new Dimension(b.getPreferredSize().width + 6, 32));
            b.addActionListener(e -> {
                setSelected(k);
                onChange.accept(k);
            });
            buttons[i] = b;
            add(b);
        }
        restyle();
    }

    public int selected() { return selected; }

    public void setSelected(int i) {
        selected = i;
        restyle();
    }

    private void restyle() {
        Color track = Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG;
        for (int i = 0; i < buttons.length; i++) {
            boolean on = i == selected;
            buttons[i].setBackground(on ? (Theme.isDark() ? new Color(0x636366) : Theme.SURFACE) : track);
            buttons[i].setForeground(on ? Theme.DARK : Theme.MUTED);
            buttons[i].getAccessibleContext().setAccessibleDescription(on ? I18n.t("Filtre actif") : null);
        }
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
        g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
        g2.dispose();
    }
}
