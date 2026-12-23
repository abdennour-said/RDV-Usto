package ui.assistant;

import ui.common.Maw3idiMark;
import ui.common.Motion;
import ui.common.Theme;

import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;

/**
 * Maw3idi's animated face (page header and chat). It is calm by default and blinks now and then;
 * while the user types it looks down at the message and nods; while it thinks it looks up, its eyes
 * wander and its spark turns. With "less motion" it stays still (only the eyes change direction).
 * A JPanel (not a bare JComponent) so it has an accessible context.
 */
public class Maw3idiFace extends JPanel {
    public enum Mood { IDLE, LISTENING, THINKING }

    private final int size;
    private Mood mood = Mood.IDLE;
    private final Timer tick;
    private final long born = System.currentTimeMillis();
    private long listenUntil;
    private float lookX, lookY, blink, bob;     // eased each frame towards their targets
    private double spin;

    public Maw3idiFace(int size) {
        this.size = size;
        setOpaque(false);
        setPreferredSize(new Dimension(size, size));
        setMinimumSize(new Dimension(size, size));
        setMaximumSize(new Dimension(size, size));
        getAccessibleContext().setAccessibleName("Maw3idi");
        tick = new Timer(33, e -> step());
    }

    /** Thinking (the model is answering) or calm. */
    public void setThinking(boolean on) {
        mood = on ? Mood.THINKING : (System.currentTimeMillis() < listenUntil ? Mood.LISTENING : Mood.IDLE);
        repaint();
    }

    /** A key was typed: listen for a little while (back to calm 1.2 s after the last key). */
    public void heardKey() {
        listenUntil = System.currentTimeMillis() + 1200;
        if (mood != Mood.THINKING) mood = Mood.LISTENING;
    }

    public Mood mood() { return mood; }

    private void step() {
        long now = System.currentTimeMillis();
        if (mood == Mood.LISTENING && now > listenUntil) mood = Mood.IDLE;
        double t = (now - born) / 1000.0;
        boolean still = Motion.reduced();
        float tx = 0, ty = 0, tb = 0;
        switch (mood) {
            case LISTENING -> { ty = 0.9f; tb = still ? 0 : (float) Math.sin(t * 7) * 0.8f; }
            case THINKING -> { ty = -0.9f; tx = still ? 0.6f : (float) Math.sin(t * 2.2) * 0.9f; tb = still ? 0 : (float) Math.sin(t * 3) * 1.2f; }
            default -> { tb = still ? 0 : (float) Math.sin(t * 1.4) * 0.5f; }
        }
        lookX += (tx - lookX) * 0.25f;
        lookY += (ty - lookY) * 0.25f;
        bob += (tb - bob) * 0.3f;
        if (mood == Mood.THINKING && !still) spin += 0.12;
        long b = (now - born) % 3800;                         // a blink every 3.8 s (not while thinking)
        blink = mood == Mood.THINKING || still || b > 170 ? 0 : (float) Math.sin(Math.PI * b / 170.0);
        repaint();
    }

    @Override public void addNotify() {
        super.addNotify();
        tick.start();
    }

    @Override public void removeNotify() {
        tick.stop();
        super.removeNotify();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float s = size;
        // a round badge with the accent gradient, and a soft halo while thinking
        if (mood == Mood.THINKING) {
            float pulse = Motion.reduced() ? 0.5f : (float) (0.5 + 0.5 * Math.sin((System.currentTimeMillis() - born) / 260.0));
            g2.setColor(new Color(Theme.PRIMARY.getRed(), Theme.PRIMARY.getGreen(), Theme.PRIMARY.getBlue(), (int) (40 + 40 * pulse)));
            g2.fill(new Ellipse2D.Float(0, 0, s, s));
        }
        float inset = s * 0.06f;
        g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, s, s, Theme.GRADIENT_END));
        g2.fill(new Ellipse2D.Float(inset, inset, s - 2 * inset, s - 2 * inset));
        float k = s / 24f * 0.66f;
        g2.translate(s * 0.15, s * 0.16 + bob * s / 60f);
        g2.scale(k, k);
        Maw3idiMark.filled(g2, Color.WHITE, Theme.PRIMARY, new Color(0xFFD36E), lookX, lookY, blink, spin);
        g2.dispose();
    }
}
