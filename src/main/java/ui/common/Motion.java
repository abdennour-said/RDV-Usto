package ui.common;

import javax.swing.Timer;
import java.util.function.DoubleConsumer;
import java.util.prefs.Preferences;

/**
 * The app's motion, after Apple's "Designing Fluid Interfaces" (WWDC 2018): springs instead of fixed-length
 * animations. A spring always starts from where the thing is now, keeps its speed when it is sent somewhere
 * else (so an animation can be interrupted and reversed at any moment, without a jump), and settles by
 * itself. It is set with Apple's two numbers: the damping ratio (1 = no bounce) and the response (how
 * quickly it gets there, in seconds).
 * <p>
 * {@link #reduced()}: people sensitive to motion (the Mac's "Reduce motion", or "Réduire les animations" in
 * Apparence) get no movement: springs jump to their end, and moving surfaces only fade.
 */
public final class Motion {
    private Motion() {}

    private static final Preferences PREFS = Preferences.userNodeForPackage(Motion.class);
    private static volatile Boolean systemReduced;            // the Mac's own setting, read once

    /** Damping 1, response 0.4: moving something somewhere (Apple's default, no bounce). */
    public static final double MOVE = 0.4;
    /** Damping 1, response 0.3: a panel or a sheet opening. */
    public static final double SHEET = 0.3;
    /** Response of a pressed button going down (instant feel). */
    public static final double PRESS = 0.12;

    /** True when animations must be replaced by simple changes or short fades. */
    public static boolean reduced() {
        String choice = PREFS.get("reduce_motion", "system");
        if (choice.equals("on")) return true;
        if (choice.equals("off")) return false;
        Boolean s = systemReduced;
        return s != null && s;
    }

    /** "Réduire les animations" in Apparence: on, off, or "system" (follow the computer). */
    public static void setReduced(Boolean on) {
        PREFS.put("reduce_motion", on == null ? "system" : on ? "on" : "off");
    }

    public static boolean systemReduced() { return systemReduced != null && systemReduced; }

    /** Reads the Mac's "Reduce motion" accessibility setting in the background, once at start. */
    public static void readSystemSetting() {
        Thread t = new Thread(() -> {
            boolean on = false;
            try {
                if (System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac")) {
                    Process p = new ProcessBuilder("defaults", "read", "com.apple.universalaccess", "reduceMotion")
                            .redirectErrorStream(true).start();
                    String out = new String(p.getInputStream().readAllBytes()).strip();
                    p.waitFor();
                    on = out.equals("1");
                }
            } catch (Exception ignored) {
                // unknown: animations stay on
            }
            systemReduced = on;
        }, "reduce-motion");
        t.setDaemon(true);
        t.start();
    }

    // =====================================================================
    // Spring
    // =====================================================================
    /**
     * One value moved by a spring (a width, a scale, a 0–1 progress…). {@link #animateTo} can be called
     * at any time, also while it moves: it goes on from its current value and speed, towards the new target.
     * Frames come on the interface thread, about 60 per second.
     */
    public static final class Spring {
        private final double damping, response, epsilon;
        private final DoubleConsumer onFrame;
        private Runnable onRest;
        private double value, velocity, target;
        private long last;
        private final Timer timer;

        /**
         * @param damping  1 = no overshoot; below 1 = a little bounce (only after a gesture that had momentum)
         * @param response seconds to (almost) get there; not a fixed duration
         * @param epsilon  how close counts as arrived (0.5 for pixels, 0.002 for a 0–1 progress)
         */
        public Spring(double start, double damping, double response, double epsilon, DoubleConsumer onFrame) {
            this.value = start;
            this.target = start;
            this.damping = damping;
            this.response = response;
            this.epsilon = epsilon;
            this.onFrame = onFrame;
            this.timer = new Timer(15, e -> step());
            this.timer.setCoalesce(true);
        }

        public double value() { return value; }
        public double target() { return target; }
        public boolean moving() { return timer.isRunning(); }

        /** What to do once it settled (replaces the previous one). */
        public Spring then(Runnable r) {
            this.onRest = r;
            return this;
        }

        /** Moves to {@code t} from wherever it is now, keeping its current speed. Reduced motion: jumps there. */
        public void animateTo(double t) {
            target = t;
            if (reduced()) {
                jumpTo(t);
                return;
            }
            if (!timer.isRunning()) {
                last = System.nanoTime();
                timer.start();
            }
        }

        /** Goes there at once, with no motion. */
        public void jumpTo(double t) {
            timer.stop();
            target = t;
            value = t;
            velocity = 0;
            onFrame.accept(value);
            if (onRest != null) onRest.run();
        }

        /** Sets the value with no frame and no end action (to start a motion from a known place). */
        public void jumpToQuietly(double t) {
            timer.stop();
            target = t;
            value = t;
            velocity = 0;
        }

        private void step() {
            long now = System.nanoTime();
            double dt = Math.min(0.05, (now - last) / 1e9);    // a slow frame never makes it jump
            last = now;
            // Apple's parameters as physics (mass 1): stiffness from the response, friction from the damping ratio
            double stiffness = Math.pow(2 * Math.PI / response, 2);
            double friction = 4 * Math.PI * damping / response;
            int sub = 4;                                      // small steps: stable even at 30 frames per second
            for (int i = 0; i < sub; i++) {
                double h = dt / sub;
                double accel = -stiffness * (value - target) - friction * velocity;
                velocity += accel * h;
                value += velocity * h;
            }
            if (Math.abs(value - target) < epsilon && Math.abs(velocity) < epsilon * 10) {
                timer.stop();
                value = target;
                velocity = 0;
                onFrame.accept(value);
                if (onRest != null) onRest.run();
                return;
            }
            onFrame.accept(value);
        }
    }
}
