package ui.common;

import javax.swing.JButton;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;

public final class Buttons {
    private Buttons() {}

    /** The main action: filled with the accent colour, white text (Apple's "filled" button). */
    public static JButton primary(String text)   { return make(text, Theme.PRIMARY, Color.WHITE, false); }

    /**
     * Other actions: a light tint of the accent with the accent as text, no outline (USTO-Pay's "Versement"
     * pills, Apple's "tinted" button). It shows on white cards and on the grey page alike.
     */
    public static JButton secondary(String text) { return make(text, Theme.PEACH, Theme.PRIMARY_TEXT, true); }

    private static JButton make(String text, Color bg, Color fg, boolean quiet) {
        JButton b = new PressButton(text);
        b.setFont(Theme.font(Font.BOLD, 14));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBackground(bg);
        b.setForeground(fg);
        // no outline: the fill alone shows the button; the hover / pressed fill is a touch deeper
        Color deeper = quiet ? blend(Theme.PEACH, Theme.PRIMARY, 0.10) : Theme.PRIMARY_HOVER;
        b.putClientProperty("FlatLaf.style", "borderWidth: 0; arc: 12; hoverBackground: " + hex(deeper)
                + "; pressedBackground: " + hex(deeper)
                + "; disabledBackground: " + hex(Theme.NEUTRAL_BG) + "; disabledText: " + hex(Theme.MUTED));
        b.setPreferredSize(new Dimension(b.getPreferredSize().width + 28, 40));
        return b;
    }

    private static Color blend(Color a, Color b, double part) {
        return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * part),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * part),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * part));
    }

    private static String hex(Color c) { return String.format("#%06X", c.getRGB() & 0xFFFFFF); }

    /**
     * A button that reacts the moment it is pressed, not when it is released (Apple: "respond on press"):
     * it sinks to 97 % with a spring and comes back up when released. With reduced motion it does not move.
     */
    private static final class PressButton extends JButton {
        private double scale = 1;
        private final Motion.Spring spring = new Motion.Spring(1, 1.0, 0.18, 0.0008, v -> {
            scale = v;
            repaint();
        });

        PressButton(String text) {
            super(text);
            getModel().addChangeListener(e -> {
                if (Motion.reduced()) return;
                double to = getModel().isArmed() && getModel().isPressed() ? 0.97 : 1.0;
                if (to != spring.target()) spring.animateTo(to);
            });
        }

        @Override public void paint(java.awt.Graphics g) {
            if (scale == 1) {
                super.paint(g);
                return;
            }
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            double cx = getWidth() / 2.0, cy = getHeight() / 2.0;
            g2.translate(cx, cy);
            g2.scale(scale, scale);
            g2.translate(-cx, -cy);
            super.paint(g2);
            g2.dispose();
        }
    }
}
