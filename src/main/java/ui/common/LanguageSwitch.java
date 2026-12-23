package ui.common;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

/**
 * "Français | English | العربية": three small round buttons, each written in its own language so
 * anyone can find theirs. Choosing one calls {@link I18n#switchTo}, which rebuilds the window.
 */
public class LanguageSwitch extends JPanel {

    /** @param compact smaller buttons (footer); otherwise the size used on the login and settings pages */
    public LanguageSwitch(boolean compact) {
        super(new FlowLayout(FlowLayout.LEADING, 0, 0));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));     // the track shows around the choices
        getAccessibleContext().setAccessibleName(I18n.t("Langue"));
        ButtonGroup group = new ButtonGroup();
        for (I18n.Language l : I18n.Language.values()) {
            Choice b = new Choice(l, compact);
            group.add(b);
            add(b);
        }
    }

    /** Apple's segmented control: a grey rounded track, the chosen language on a raised white pill. */
    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int h = getHeight();
        g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
        g2.fillRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
        g2.dispose();
    }

    private static final class Choice extends JToggleButton {
        Choice(I18n.Language language, boolean compact) {
            super(language.nativeName);
            setSelected(I18n.language() == language);
            // "العربية" always in the Arabic font (the French/English font has no Arabic letters)
            setFont(language == I18n.Language.AR ? Theme.arabicFont(Font.BOLD, compact ? 12 : 14)
                                                 : Theme.font(Font.BOLD, compact ? 11 : 13));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(compact ? BorderFactory.createEmptyBorder(4, 10, 4, 10) : BorderFactory.createEmptyBorder(8, 16, 8, 16));
            getAccessibleContext().setAccessibleName(language.nativeName);
            setToolTipText(language.nativeName);
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            // after the click has been drawn, rebuild the window in the new language
            addActionListener(e -> javax.swing.SwingUtilities.invokeLater(() -> I18n.switchTo(language)));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean on = isSelected();
            if (on) {                                               // the raised pill, with a faint shadow
                g2.setColor(new Color(0, 0, 0, Theme.isDark() ? 60 : 22));
                g2.fillRoundRect(0, 1, w - 1, h - 1, h, h);
                g2.setColor(Theme.isDark() ? new Color(0x636366) : Theme.SURFACE);
                g2.fillRoundRect(0, 0, w - 1, h - 2, h, h);
            } else if (getModel().isRollover()) {
                g2.setColor(new Color(Theme.isDark() ? 255 : 0, Theme.isDark() ? 255 : 0, Theme.isDark() ? 255 : 0, 14));
                g2.fillRoundRect(0, 0, w - 1, h - 1, h, h);
            }
            if (isFocusOwner()) {
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRoundRect(1, 1, w - 3, h - 3, h, h);
            }
            g2.dispose();
            setForeground(on ? Theme.DARK : Theme.MUTED);
            super.paintComponent(g);
        }
    }
}
