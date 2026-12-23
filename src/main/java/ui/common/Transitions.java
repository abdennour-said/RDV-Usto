package ui.common;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import java.awt.AlphaComposite;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * The app's transitions, after Apple: a page change cross-fades (the old page fades out over the new one);
 * the assistant's small window grows out of the round button and shrinks back into it ("if something
 * disappears one way, we expect it to emerge from where it came"), and it can be reversed mid-way.
 */
final class Transitions {
    private Transitions() {}

    /** A sharp picture of the component as it is on screen (Retina: at the screen's own scale). */
    static BufferedImage snapshot(Component c) {
        double scale = c.getGraphicsConfiguration() == null ? 1 : c.getGraphicsConfiguration().getDefaultTransform().getScaleX();
        int w = Math.max(1, c.getWidth()), h = Math.max(1, c.getHeight());
        BufferedImage img = new BufferedImage((int) Math.ceil(w * scale), (int) Math.ceil(h * scale), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.scale(scale, scale);
        c.paint(g);
        g.dispose();
        return img;
    }

    // =====================================================================
    // Page cross-fade
    // =====================================================================
    /** Lays {@code before} over the new page and fades it away. It never catches clicks. */
    static void crossFade(JLayeredPane stage, Rectangle bounds, BufferedImage before) {
        if (Motion.reduced()) return;
        Fade f = new Fade(before);
        f.setBounds(bounds);
        stage.add(f, Integer.valueOf(JLayeredPane.DEFAULT_LAYER + 1));
        Motion.Spring s = new Motion.Spring(1, 1.0, 0.22, 0.01, v -> {
            f.alpha = (float) Math.max(0, Math.min(1, v));
            f.repaint();
        });
        s.then(() -> {
            stage.remove(f);
            stage.repaint(f.getBounds());
        });
        s.animateTo(0);
    }

    private static final class Fade extends JComponent {
        private final BufferedImage image;
        float alpha = 1;

        Fade(BufferedImage image) {
            this.image = image;
            setOpaque(false);
        }

        @Override public boolean contains(int x, int y) { return false; }   // clicks go to the new page

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(image, 0, 0, getWidth(), getHeight(), null);
            g2.dispose();
        }
    }

    // =====================================================================
    // The assistant window growing out of the round button
    // =====================================================================
    /**
     * Opens or closes {@code popup} from the {@code anchor} (the round button). While it moves, a picture of
     * the window is drawn growing from the button's centre and fading in, with its shadow; at the end the
     * real window takes its place. Calling it again while it moves turns it back from where it is.
     */
    static final class Grow extends JComponent {
        private final JLayeredPane stage;
        private final JComponent popup;
        private final Component anchor;
        private final Motion.Spring progress;
        private BufferedImage picture;
        private Rectangle target;
        private double p;
        private Runnable whenOpen, whenClosed;

        Grow(JLayeredPane stage, JComponent popup, Component anchor) {
            this.stage = stage;
            this.popup = popup;
            this.anchor = anchor;
            setOpaque(false);
            progress = new Motion.Spring(0, 1.0, Motion.SHEET, 0.002, v -> {
                p = Math.max(0, Math.min(1, v));
                repaint();
            });
        }

        @Override public boolean contains(int x, int y) { return false; }

        /** Opens (the popup must already have its bounds and content); {@code done} runs when it is in place. */
        void open(Runnable done) {
            whenOpen = done;
            target = popup.getBounds();
            popup.validate();
            if (picture == null || !progress.moving()) picture = Transitions.snapshot(popup);
            popup.setVisible(false);
            start();
            progress.then(() -> {
                if (progress.target() == 1) finishOpen();
            });
            progress.animateTo(1);
        }

        void close(Runnable done) {
            whenClosed = done;
            target = popup.getBounds();
            if (popup.isVisible()) {
                picture = Transitions.snapshot(popup);
                popup.setVisible(false);
                progress.jumpToQuietly(1);
            }
            start();
            progress.then(() -> {
                if (progress.target() == 0) finishClose();
            });
            progress.animateTo(0);
        }

        private void start() {
            if (getParent() == null) {
                setBounds(0, 0, stage.getWidth(), stage.getHeight());
                stage.add(this, JLayeredPane.POPUP_LAYER);
            }
        }

        private void finishOpen() {
            stage.remove(this);
            popup.setVisible(true);
            stage.repaint();
            if (whenOpen != null) whenOpen.run();
        }

        private void finishClose() {
            stage.remove(this);
            stage.repaint();
            if (whenClosed != null) whenClosed.run();
        }

        @Override protected void paintComponent(Graphics g) {
            if (picture == null || target == null) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // from the button's centre (scale 0.3) to the window's place (scale 1)
            Rectangle a = javax.swing.SwingUtilities.convertRectangle(anchor.getParent(), anchor.getBounds(), this);
            double ax = a.getCenterX(), ay = a.getCenterY();
            double s = 0.3 + 0.7 * p;
            double cx = ax + (target.getCenterX() - ax) * p, cy = ay + (target.getCenterY() - ay) * p;
            int w = (int) Math.round(target.width * s), h = (int) Math.round(target.height * s);
            int x = (int) Math.round(cx - w / 2.0), y = (int) Math.round(cy - h / 2.0);
            float alpha = (float) Math.min(1, p * 1.6);
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            Depth.shadow(g2, x, y, w, h, 18, 18);
            g2.drawImage(picture, x, y, w, h, null);
            g2.dispose();
        }
    }
}
