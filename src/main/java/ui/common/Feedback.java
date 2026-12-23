package ui.common;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Small answers to what the user does, following Emil Kowalski's design-engineering rules
 * (used by the student interface):
 * <ul>
 *   <li>{@link Press}: a card or button sinks a little while pressed and springs back on release;</li>
 *   <li>{@link #busy}: a button keeps its colour and shows a fast spinner while the server works;</li>
 *   <li>{@link #error}: an error fades in, and the form shakes "no".</li>
 * </ul>
 * Each one gives way to "Réduire les animations".
 */
public final class Feedback {
    private Feedback() {}

    // =====================================================================
    // Press
    // =====================================================================
    /**
     * Press feedback for a custom component. Keep it in a field, add {@link #listener()} to the component
     * (and to its children if they take the mouse), and paint through {@link #scaled}:
     * <pre>
     * public void paint(Graphics g) { Graphics2D g2 = press.scaled(g); super.paint(g2); g2.dispose(); }
     * </pre>
     */
    public static final class Press {
        private final JComponent owner;
        private final double depth;
        private double scale = 1;
        private final Motion.Spring spring;
        private final MouseAdapter listener = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (owner.isEnabled() && SwingUtilities.isLeftMouseButton(e)) spring.animateTo(depth);
            }
            @Override public void mouseReleased(MouseEvent e) { spring.animateTo(1); }   // release: always quick
            @Override public void mouseExited(MouseEvent e) {
                if (owner.getMousePosition(true) == null) spring.animateTo(1);   // left the card, not just a child
            }
        };

        /** @param depth the pressed size: 0.97 for buttons and cards, 0.95 for small chips */
        public Press(JComponent owner, double depth) {
            this.owner = owner;
            this.depth = depth;
            this.spring = new Motion.Spring(1, 1, Motion.PRESS, 0.0005, v -> {
                scale = v;
                owner.repaint();
            });
        }

        public MouseAdapter listener() { return listener; }

        /** A copy of {@code g}, scaled around the centre while pressed. The caller disposes it. */
        public Graphics2D scaled(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            if (scale < 0.9999) {
                double cx = owner.getWidth() / 2.0, cy = owner.getHeight() / 2.0;
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g2.translate(cx, cy);
                g2.scale(scale, scale);
                g2.translate(-cx, -cy);
            }
            return g2;
        }
    }

    // =====================================================================
    // Busy button
    // =====================================================================
    private record Saved(String text, Icon icon, Icon disabledIcon, Object style, Spinner spinner) {}
    private static final Map<AbstractButton, Saved> BUSY = new WeakHashMap<>();

    /**
     * While {@code on}: the button is disabled but keeps its colours, shows {@code text} (null = its own)
     * and a spinner turning once every 0.7 s (a quick spinner makes the wait feel shorter).
     * Off: text, icon, style and the enabled state come back.
     */
    public static void busy(AbstractButton b, boolean on, String text) {
        Saved s = BUSY.get(b);
        if (on) {
            if (s == null) {
                Spinner sp = new Spinner(b, 16, b.getForeground());
                s = new Saved(b.getText(), b.getIcon(), b.getDisabledIcon(), b.getClientProperty("FlatLaf.style"), sp);
                BUSY.put(b, s);
            }
            String style = s.style() == null ? "" : s.style() + "; ";
            b.putClientProperty("FlatLaf.style", style + "disabledBackground: " + hex(b.getBackground())
                    + "; disabledText: " + hex(b.getForeground()));
            if (text != null) b.setText(text);
            b.setIcon(s.spinner());
            b.setDisabledIcon(s.spinner());
            b.setIconTextGap(8);
            b.setEnabled(false);
            s.spinner().start();
        } else {
            if (s != null) {
                BUSY.remove(b);
                s.spinner().stop();
                b.putClientProperty("FlatLaf.style", s.style());
                b.setText(s.text());
                b.setIcon(s.icon());
                b.setDisabledIcon(s.disabledIcon());
            }
            b.setEnabled(true);
        }
    }

    private static String hex(Color c) { return String.format("#%06X", c.getRGB() & 0xFFFFFF); }

    /** A fast-turning arc with a faint full ring behind it. */
    public static final class Spinner implements Icon {
        private final int size;
        private final Color color;
        private final Timer timer;
        private double angle;

        public Spinner(JComponent owner, int size, Color color) {
            this.size = size;
            this.color = color;
            this.timer = new Timer(16, e -> {
                angle = (angle + 360 * 0.016 / 0.7) % 360;
                owner.repaint();
            });
            this.timer.setCoalesce(true);
        }

        public void start() { if (!timer.isRunning()) timer.start(); }
        public void stop() { timer.stop(); }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 70));
            g2.drawOval(x + 1, y + 1, size - 3, size - 3);
            g2.setColor(color);
            g2.draw(new Arc2D.Double(x + 1, y + 1, size - 3, size - 3, -angle, 100, Arc2D.OPEN));
            g2.dispose();
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }
    }

    // =====================================================================
    // Errors
    // =====================================================================
    /** Shows {@code text} in {@code label} in the error colour, fading in, and shakes {@code form} (may be null). */
    public static void error(JLabel label, String text, JComponent form) {
        label.setText(text);
        fadeIn(label, Theme.ERROR);
        if (form != null) shake(form);
    }

    /** The label's colour goes from transparent to {@code to} in about 0.18 s (ease-out). */
    public static void fadeIn(JLabel label, Color to) {
        if (Motion.reduced()) {
            label.setForeground(to);
            return;
        }
        long start = System.nanoTime();
        label.setForeground(new Color(to.getRed(), to.getGreen(), to.getBlue(), 0));
        Timer t = new Timer(15, null);
        t.addActionListener(e -> {
            double p = Math.min(1, (System.nanoTime() - start) / 1e9 / 0.18);
            double eased = 1 - Math.pow(1 - p, 3);
            label.setForeground(new Color(to.getRed(), to.getGreen(), to.getBlue(), (int) Math.round(255 * eased)));
            if (p >= 1) t.stop();
        });
        t.setCoalesce(true);
        t.start();
    }

    /** A short damped side-to-side shake (about 0.4 s), like a Mac refusing a password. */
    public static void shake(JComponent c) {
        if (Motion.reduced() || c.getParent() == null) return;
        Container parent = c.getParent();
        parent.validate();                                    // the error text first finds its place
        int baseX = c.getX(), y = c.getY();
        long start = System.nanoTime();
        Timer t = new Timer(15, null);
        t.addActionListener(e -> {
            double s = (System.nanoTime() - start) / 1e9;
            double duration = 0.42;
            if (s >= duration) {
                t.stop();
                c.setLocation(baseX, y);
                parent.revalidate();
                return;
            }
            double decay = 1 - s / duration;
            c.setLocation(baseX + (int) Math.round(Math.sin(s * 2 * Math.PI * 7) * 9 * decay * decay), y);
        });
        t.setCoalesce(true);
        t.start();
    }
}
