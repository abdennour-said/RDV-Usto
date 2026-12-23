package ui.common;

import javax.swing.JButton;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * The round assistant button floating in the corner of every page (bottom right; bottom left in
 * Arabic). A chat bubble with a sparkle, in the accent colour; one click opens the assistant.
 */
public class AssistantBubble extends JButton {
    public static final int SIZE = 60;                       // with room for the shadow
    private static final int CIRCLE = 52;

    public AssistantBubble(Runnable open) {
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(I18n.t("Maw3idi"));
        getAccessibleContext().setAccessibleName(I18n.t("Ouvrir Maw3idi"));
        setPreferredSize(new Dimension(SIZE, SIZE));
        setSize(SIZE, SIZE);
        addActionListener(e -> open.run());
    }

    /** Only the circle reacts to the mouse, not the transparent corners. */
    @Override public boolean contains(int x, int y) {
        int c = (SIZE - CIRCLE) / 2;
        double dx = x - (c + CIRCLE / 2.0), dy = y - (c + CIRCLE / 2.0);
        return dx * dx + dy * dy <= (CIRCLE / 2.0) * (CIRCLE / 2.0);
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int c = (SIZE - CIRCLE) / 2;
        boolean hover = getModel().isRollover();
        boolean pressed = getModel().isPressed();

        // soft shadow under the circle
        for (int i = 3; i >= 1; i--) {
            g2.setColor(new Color(0, 0, 0, 14));
            g2.fill(new Ellipse2D.Float(c - i + 1, c - i + 3, CIRCLE + 2 * i - 2, CIRCLE + 2 * i - 2));
        }
        // the circle
        g2.setColor(hover || pressed ? Theme.PRIMARY_HOVER : Theme.PRIMARY);
        float shrink = pressed ? 1.5f : 0f;
        g2.fill(new Ellipse2D.Float(c + shrink, c + shrink, CIRCLE - 2 * shrink, CIRCLE - 2 * shrink));
        if (isFocusOwner()) {                                // keyboard focus ring
            g2.setColor(Theme.ACCENT);
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(new Ellipse2D.Float(c - 2, c - 2, CIRCLE + 4, CIRCLE + 4));
        }

        // Maw3idi's face, white on the circle; it blinks now and then
        Graphics2D f = (Graphics2D) g2.create();
        f.translate(c + 9, c + 10);
        f.scale(1.42, 1.42);
        f.setStroke(new BasicStroke(2f));
        Maw3idiMark.filled(f, Color.WHITE, hover || pressed ? Theme.PRIMARY_HOVER : Theme.PRIMARY, new Color(0xFFD36E), 0, 0, blink, 0);
        f.dispose();
        g2.dispose();
    }

    private float blink;
    private javax.swing.Timer blinker;

    /** A blink every few seconds (none when the user asked for less motion). */
    @Override public void addNotify() {
        super.addNotify();
        if (blinker == null) {
            long[] start = {0};
            blinker = new javax.swing.Timer(30, e -> {
                long t = System.currentTimeMillis() % 4200;
                float b = Motion.reduced() || t > 180 ? 0 : (float) Math.sin(Math.PI * t / 180.0);
                if (b != blink) {
                    blink = b;
                    repaint();
                }
            });
        }
        blinker.start();
    }

    @Override public void removeNotify() {
        if (blinker != null) blinker.stop();
        super.removeNotify();
    }

    /** x of the drawing, mirrored for right-to-left (Arabic). The drawing is 60 pixels wide. */
    private static float x(float x, boolean ltr) { return ltr ? x : SIZE - x; }
}
