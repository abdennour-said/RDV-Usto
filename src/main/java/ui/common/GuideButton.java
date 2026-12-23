package ui.common;

import javax.swing.JButton;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

/**
 * The round "?" button of the top bar, beside the bell: replays the step-by-step guide of the window
 * (as F1 does). Drawn like the bell; shown only in a window that has a guide.
 */
public class GuideButton extends JButton {

    public GuideButton() {
        setPreferredSize(new Dimension(44, 44));
        setMinimumSize(new Dimension(44, 44));          // GridBagLayout falls back to the minimum when space is short: keep it whole
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        String name = I18n.t("Revoir le guide de l'application (F1)");
        setToolTipText(name);
        getAccessibleContext().setAccessibleName(name);
        getModel().addChangeListener(e -> repaint());
        addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { repaint(); }
            @Override public void focusLost(FocusEvent e) { repaint(); }
        });
        addActionListener(e -> {
            if (SwingUtilities.getWindowAncestor(this) instanceof AppShell shell) shell.startGuide();
        });
        setVisible(false);
    }

    /** Appears once it is in a window that has a guide. */
    @Override public void addNotify() {
        super.addNotify();
        SwingUtilities.invokeLater(() -> setVisible(SwingUtilities.getWindowAncestor(this) instanceof AppShell shell && shell.hasGuide()));
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        if (getModel().isRollover() || getModel().isPressed() || isFocusOwner()) {
            g2.setColor(getModel().isPressed() ? Theme.PEACH : Theme.HOVER);
            g2.fillOval(0, 0, w - 1, h - 1);
        }
        if (isFocusOwner()) {
            g2.setColor(Theme.ACCENT);
            g2.setStroke(new BasicStroke(2f));
            g2.drawOval(1, 1, w - 3, h - 3);
        }
        // a circle with a "?" in it, the size of the bell
        int d = 22, x = (w - d) / 2, y = (h - d) / 2;
        g2.setColor(Theme.PRIMARY);
        g2.setStroke(new BasicStroke(1.8f));
        g2.drawOval(x, y, d, d);
        g2.setFont(Theme.font(Font.BOLD, 14));
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString("?", x + (d - fm.stringWidth("?")) / 2f + 0.5f, y + (d + fm.getAscent() - fm.getDescent()) / 2f);
        g2.dispose();
    }
}
