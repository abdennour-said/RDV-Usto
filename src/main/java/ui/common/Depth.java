package ui.common;

import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLayeredPane;
import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * Depth, after Apple's materials: floating surfaces (the assistant window, the guide card) cast a soft shadow,
 * bigger surfaces a deeper one; a dialog dims the window behind it ("dim to focus"), and the dimming fades in
 * and out instead of appearing at once.
 */
public final class Depth {
    private Depth() {}

    private static boolean installed;

    /** Once at start: every modal dialog of the app dims its window while it is open. */
    public static void install() {
        if (installed) return;
        installed = true;
        Toolkit.getDefaultToolkit().addAWTEventListener(e -> {
            if (!(e instanceof WindowEvent we) || !(we.getWindow() instanceof JDialog d) || !d.isModal()) return;
            if (!(d.getOwner() instanceof JFrame owner) || !owner.isShowing()) return;
            if (we.getID() == WindowEvent.WINDOW_OPENED) Scrim.show(owner, d);
            else if (we.getID() == WindowEvent.WINDOW_CLOSED || we.getID() == WindowEvent.WINDOW_CLOSING) Scrim.hide(owner, d);
        }, AWTEvent.WINDOW_EVENT_MASK);
    }

    /**
     * A soft shadow under a rounded rectangle, painted in layers that fade outwards. {@code depth} is how
     * far it spreads (in pixels): larger surfaces read as thicker, so they get a deeper shadow.
     */
    public static void shadow(Graphics2D g, int x, int y, int w, int h, int arc, int depth) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int dy = Math.max(2, depth / 3);                          // light comes from above: the shadow falls a little lower
        float strength = Theme.isDark() ? 0.42f : 0.16f;
        for (int i = depth; i >= 1; i--) {
            float t = 1f - (float) i / depth;
            float alpha = strength * t * t / depth * 2.2f;
            g2.setColor(new Color(0, 0, 0, Math.min(1f, alpha)));
            g2.fill(new RoundRectangle2D.Float(x - i, y - i + dy, w + 2 * i, h + 2 * i, arc + i * 2, arc + i * 2));
        }
        g2.dispose();
    }

    /** The dimming layer of one window, behind its dialog. */
    private static final class Scrim extends JComponent {
        private float alpha;
        private final Motion.Spring fade;
        private int dialogs;

        private Scrim() {
            setOpaque(false);
            fade = new Motion.Spring(0, 1.0, Motion.SHEET, 0.004, v -> {
                alpha = (float) Math.max(0, Math.min(1, v));
                repaint();
            });
        }

        static void show(JFrame owner, JDialog d) {
            JLayeredPane layers = owner.getLayeredPane();
            Scrim s = find(layers);
            if (s == null) {
                s = new Scrim();
                s.setBounds(0, 0, layers.getWidth(), layers.getHeight());
                layers.add(s, JLayeredPane.MODAL_LAYER);
                Scrim own = s;
                owner.addComponentListener(new java.awt.event.ComponentAdapter() {
                    @Override public void componentResized(java.awt.event.ComponentEvent e) {
                        own.setBounds(0, 0, layers.getWidth(), layers.getHeight());
                    }
                });
            }
            s.dialogs++;
            s.setVisible(true);
            Scrim scrim = s;
            scrim.fade.then(null);
            if (Motion.reduced()) scrim.fade.jumpTo(1); else scrim.fade.animateTo(1);
        }

        static void hide(JFrame owner, JDialog d) {
            Scrim s = find(owner.getLayeredPane());
            if (s == null) return;
            s.dialogs = Math.max(0, s.dialogs - 1);
            if (s.dialogs > 0) return;
            s.fade.then(() -> {
                if (s.dialogs == 0) s.setVisible(false);
            });
            s.fade.animateTo(0);
        }

        private static Scrim find(JLayeredPane layers) {
            for (java.awt.Component c : layers.getComponentsInLayer(JLayeredPane.MODAL_LAYER)) {
                if (c instanceof Scrim s) return s;
            }
            return null;
        }

        @Override protected void paintComponent(Graphics g) {
            if (alpha <= 0) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setColor(new Color(0x12, 0x0C, 0x08, Math.round(alpha * (Theme.isDark() ? 110 : 85))));
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.dispose();
        }
    }
}
