package ui.common;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Line icons of the side menu, one per menu key (the same keys for the three roles).
 * Drawn on a 24 x 24 grid with lines, so they stay sharp and take any colour.
 */
public class NavIcon implements Icon {
    private final String key;
    private final int size;
    private Color color;

    public NavIcon(String key, int size) {
        this.key = key;
        this.size = size;
    }

    /** The colour changes with the entry's state (idle, hover, selected). */
    public void setColor(Color c) { this.color = c; }

    @Override public int getIconWidth() { return size; }
    @Override public int getIconHeight() { return size; }

    @Override public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.translate(x, y);
        g2.scale(size / 24.0, size / 24.0);
        g2.setColor(color != null ? color : Theme.MUTED);
        g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (key) {
            case "dashboard" -> dashboard(g2);
            case "book" -> calendar(g2, "plus");
            case "mine" -> calendar(g2, "check");
            case "appointments" -> calendar(g2, "dots");
            case "availabilities" -> clock(g2);
            case "requests", "help", "faq" -> bubble(g2, !key.equals("requests"));
            case "stats" -> bars(g2);
            case "reports" -> report(g2);
            case "notifications" -> bell(g2);
            case "announcements" -> megaphone(g2);
            case "assistant" -> Maw3idiMark.outline(g2, g2.getColor());   // the calendar face of Maw3idi
            case "settings" -> gear(g2);
            case "account" -> person(g2);
            case "department", "departments" -> building(g2);
            case "services" -> layers(g2);                  // not the building: "Départements" uses it
            case "managers" -> badge(g2);
            case "users" -> people(g2);
            case "audit" -> shield(g2);
            case "support" -> headset(g2);
            case "tickets" -> inbox(g2);
            case "students" -> folderPerson(g2);
            case "palette" -> palette(g2);
            case "lock" -> lock(g2);
            case "fingerprint" -> fingerprint(g2);
            case "__logout" -> logout(g2);
            default -> g2.draw(new Ellipse2D.Float(6, 6, 12, 12));
        }
        g2.dispose();
    }

    /** Assistant: a four-pointed star with a small one beside it. */
    private static void sparkle(Graphics2D g) {
        java.awt.geom.Path2D star = new java.awt.geom.Path2D.Float();
        star.moveTo(10, 3);
        star.quadTo(11, 10, 17, 11);
        star.quadTo(11, 12, 10, 19);
        star.quadTo(9, 12, 3, 11);
        star.quadTo(9, 10, 10, 3);
        star.closePath();
        g.draw(star);
        g.drawLine(18, 3, 18, 7);
        g.drawLine(16, 5, 20, 5);
        g.drawLine(18, 16, 18, 20);
        g.drawLine(16, 18, 20, 18);
    }

    private static void megaphone(Graphics2D g) {
        java.awt.geom.Path2D horn = new java.awt.geom.Path2D.Float();
        horn.moveTo(3, 10);
        horn.lineTo(8, 10);
        horn.lineTo(18, 5);
        horn.lineTo(18, 19);
        horn.lineTo(8, 14);
        horn.lineTo(3, 14);
        horn.closePath();
        g.draw(horn);
        g.drawLine(7, 14, 9, 20);
        g.drawLine(21, 10, 21, 14);
    }

    private static void dashboard(Graphics2D g) {
        g.draw(new RoundRectangle2D.Float(3, 3, 7.5f, 9, 2.5f, 2.5f));
        g.draw(new RoundRectangle2D.Float(13.5f, 3, 7.5f, 5.5f, 2.5f, 2.5f));
        g.draw(new RoundRectangle2D.Float(13.5f, 11.5f, 7.5f, 9.5f, 2.5f, 2.5f));
        g.draw(new RoundRectangle2D.Float(3, 15.5f, 7.5f, 5.5f, 2.5f, 2.5f));
    }

    private static void calendar(Graphics2D g, String mark) {
        g.draw(new RoundRectangle2D.Float(3, 5, 18, 16, 4, 4));
        g.drawLine(3, 10, 21, 10);
        g.drawLine(8, 3, 8, 7);
        g.drawLine(16, 3, 16, 7);
        switch (mark) {
            case "plus" -> { g.drawLine(12, 13, 12, 19); g.drawLine(9, 16, 15, 16); }
            case "check" -> { g.drawLine(8, 15, 11, 18); g.drawLine(11, 18, 16, 13); }
            default -> {
                for (int cx : new int[]{8, 12, 16}) g.fill(new Ellipse2D.Float(cx - 1.1f, 13.4f, 2.2f, 2.2f));
                for (int cx : new int[]{8, 12}) g.fill(new Ellipse2D.Float(cx - 1.1f, 17.2f, 2.2f, 2.2f));
            }
        }
    }

    private static void clock(Graphics2D g) {
        g.draw(new Ellipse2D.Float(3, 3, 18, 18));
        g.drawLine(12, 7, 12, 12);
        g.drawLine(12, 12, 16, 14);
    }

    private static void bubble(Graphics2D g, boolean question) {
        Path2D b = new Path2D.Float();
        b.moveTo(7, 4); b.lineTo(17, 4); b.curveTo(19.5, 4, 21, 5.5, 21, 8); b.lineTo(21, 13);
        b.curveTo(21, 15.5, 19.5, 17, 17, 17); b.lineTo(11, 17); b.lineTo(6, 21); b.lineTo(6, 17);
        b.curveTo(4.3, 16.6, 3, 15, 3, 13); b.lineTo(3, 8); b.curveTo(3, 5.5, 4.5, 4, 7, 4); b.closePath();
        g.draw(b);
        if (question) {
            Path2D q = new Path2D.Float();
            q.moveTo(9.8, 8.6); q.curveTo(9.8, 6.3, 14.2, 6.3, 14.2, 8.6); q.curveTo(14.2, 10.2, 12, 10.2, 12, 11.8);
            g.draw(q);
            g.fill(new Ellipse2D.Float(10.9f, 13.3f, 2.2f, 2.2f));
        } else {
            g.drawLine(8, 9, 16, 9);
            g.drawLine(8, 13, 13, 13);
        }
    }

    private static void bars(Graphics2D g) {
        g.drawLine(3, 21, 21, 21);
        g.draw(new RoundRectangle2D.Float(5, 12, 3.5f, 6.5f, 1.5f, 1.5f));
        g.draw(new RoundRectangle2D.Float(10.25f, 6, 3.5f, 12.5f, 1.5f, 1.5f));
        g.draw(new RoundRectangle2D.Float(15.5f, 9, 3.5f, 9.5f, 1.5f, 1.5f));
    }

    private static void report(Graphics2D g) {
        Path2D page = new Path2D.Float();
        page.moveTo(6, 3); page.lineTo(14, 3); page.lineTo(19, 8); page.lineTo(19, 21); page.lineTo(6, 21); page.closePath();
        g.draw(page);
        g.drawLine(14, 3, 14, 8); g.drawLine(14, 8, 19, 8);
        g.drawLine(9, 18, 9, 15); g.drawLine(12, 18, 12, 12); g.drawLine(15, 18, 15, 14);
    }

    private static void bell(Graphics2D g) {
        Path2D b = new Path2D.Float();
        b.moveTo(5, 17); b.lineTo(5, 11); b.curveTo(5, 7, 8, 4, 12, 4); b.curveTo(16, 4, 19, 7, 19, 11); b.lineTo(19, 17);
        b.lineTo(20.5, 18.5); b.lineTo(3.5, 18.5); b.closePath();
        g.draw(b);
        g.draw(new Arc2D.Float(9.5f, 18.5f, 5, 4.5f, 180, 180, Arc2D.OPEN));
    }

    private static void gear(Graphics2D g) {
        g.draw(new Ellipse2D.Float(9, 9, 6, 6));
        Path2D outer = new Path2D.Float();
        int teeth = 8;
        for (int i = 0; i < teeth * 2; i++) {
            double a = Math.PI * i / teeth - Math.PI / 2;
            double r = (i % 2 == 0) ? 9.2 : 7.0;
            double a1 = a - Math.PI / teeth / 2.4, a2 = a + Math.PI / teeth / 2.4;
            double x1 = 12 + Math.cos(a1) * r, y1 = 12 + Math.sin(a1) * r;
            double x2 = 12 + Math.cos(a2) * r, y2 = 12 + Math.sin(a2) * r;
            if (i == 0) outer.moveTo(x1, y1); else outer.lineTo(x1, y1);
            outer.lineTo(x2, y2);
        }
        outer.closePath();
        g.draw(outer);
    }

    private static void person(Graphics2D g) {
        g.draw(new Ellipse2D.Float(3, 3, 18, 18));
        g.draw(new Ellipse2D.Float(9, 6.5f, 6, 6));
        Path2D s = new Path2D.Float();
        s.moveTo(6.2, 18.2); s.curveTo(7.5, 15.5, 9.5, 14.5, 12, 14.5); s.curveTo(14.5, 14.5, 16.5, 15.5, 17.8, 18.2);
        g.draw(s);
    }

    private static void building(Graphics2D g) {
        Path2D roof = new Path2D.Float();
        roof.moveTo(2.5, 9); roof.lineTo(12, 3.5); roof.lineTo(21.5, 9); roof.closePath();
        g.draw(roof);
        for (int x : new int[]{5, 10, 14, 19}) g.drawLine(x, 11, x, 18);
        g.drawLine(3, 18, 21, 18);
        g.drawLine(2, 21, 22, 21);
    }

    /** Three stacked sheets: the services (offices) of the university. */
    private static void layers(Graphics2D g) {
        Path2D top = new Path2D.Float();
        top.moveTo(12, 3.5); top.lineTo(21, 8); top.lineTo(12, 12.5); top.lineTo(3, 8); top.closePath();
        g.draw(top);
        Path2D mid = new Path2D.Float();
        mid.moveTo(3, 12); mid.lineTo(12, 16.5); mid.lineTo(21, 12);
        g.draw(mid);
        Path2D low = new Path2D.Float();
        low.moveTo(3, 16); low.lineTo(12, 20.5); low.lineTo(21, 16);
        g.draw(low);
    }

    private static void badge(Graphics2D g) {
        g.draw(new RoundRectangle2D.Float(3, 5, 18, 15, 4, 4));
        g.drawLine(10, 3, 14, 3);
        g.draw(new Ellipse2D.Float(6, 9, 5, 5));
        Path2D s = new Path2D.Float();
        s.moveTo(5.5, 17.5); s.curveTo(6.2, 15.8, 7.2, 15.2, 8.5, 15.2); s.curveTo(9.8, 15.2, 10.8, 15.8, 11.5, 17.5);
        g.draw(s);
        g.drawLine(14, 11, 18, 11);
        g.drawLine(14, 15, 17, 15);
    }

    /** Support: a headset. */
    private static void headset(Graphics2D g) {
        g.draw(new java.awt.geom.Arc2D.Float(4, 4, 16, 16, 0, 180, java.awt.geom.Arc2D.OPEN));
        g.draw(new java.awt.geom.RoundRectangle2D.Float(3, 12, 4, 6, 2, 2));
        g.draw(new java.awt.geom.RoundRectangle2D.Float(17, 12, 4, 6, 2, 2));
        Path2D mic = new Path2D.Float();
        mic.moveTo(19, 18); mic.curveTo(19, 21, 16, 21.5, 13, 21.5);
        g.draw(mic);
    }

    /** Help requests: an inbox tray. */
    private static void inbox(Graphics2D g) {
        Path2D tray = new Path2D.Float();
        tray.moveTo(3, 13); tray.lineTo(6, 5); tray.lineTo(18, 5); tray.lineTo(21, 13);
        tray.lineTo(21, 19); tray.lineTo(3, 19); tray.closePath();
        g.draw(tray);
        Path2D slot = new Path2D.Float();
        slot.moveTo(3, 13); slot.lineTo(8, 13); slot.lineTo(9.5, 15.5); slot.lineTo(14.5, 15.5); slot.lineTo(16, 13); slot.lineTo(21, 13);
        g.draw(slot);
    }

    /** Student files: a folder with a person. */
    private static void folderPerson(Graphics2D g) {
        Path2D f = new Path2D.Float();
        f.moveTo(3, 7); f.lineTo(3, 19); f.lineTo(21, 19); f.lineTo(21, 8); f.lineTo(11, 8); f.lineTo(9, 5.5); f.lineTo(3, 5.5); f.closePath();
        g.draw(f);
        g.draw(new Ellipse2D.Float(10, 10, 4, 4));
        Path2D b = new Path2D.Float();
        b.moveTo(8.5, 18); b.curveTo(8.5, 15.5, 10, 14.8, 12, 14.8); b.curveTo(14, 14.8, 15.5, 15.5, 15.5, 18);
        g.draw(b);
    }

    private static void people(Graphics2D g) {
        g.draw(new Ellipse2D.Float(5.5f, 4, 6, 6));
        Path2D body = new Path2D.Float();
        body.moveTo(2.5, 20); body.curveTo(2.5, 15, 5.5, 13, 8.5, 13); body.curveTo(11.5, 13, 14.5, 15, 14.5, 20);
        g.draw(body);
        g.draw(new Ellipse2D.Float(14, 5, 5, 5));
        Path2D back = new Path2D.Float();
        back.moveTo(16, 13.2); back.curveTo(19, 13, 21.5, 15, 21.5, 19);
        g.draw(back);
    }

    private static void shield(Graphics2D g) {
        Path2D s = new Path2D.Float();
        s.moveTo(12, 3); s.lineTo(19.5, 6); s.lineTo(19.5, 11.5); s.curveTo(19.5, 16, 16.5, 19.5, 12, 21);
        s.curveTo(7.5, 19.5, 4.5, 16, 4.5, 11.5); s.lineTo(4.5, 6); s.closePath();
        g.draw(s);
        g.drawLine(9, 12, 11, 14); g.drawLine(11, 14, 15, 10);
    }

    /** Apparence: a painter's palette with three paint dots. */
    private static void palette(Graphics2D g) {
        Path2D p = new Path2D.Float();
        p.moveTo(12, 3.5);
        p.curveTo(6.8, 3.5, 3.5, 7.3, 3.5, 12);
        p.curveTo(3.5, 16.7, 7.3, 20.5, 11.5, 20.5);
        p.curveTo(13.2, 20.5, 13.6, 19.2, 12.8, 18);
        p.curveTo(12, 16.7, 12.9, 15.3, 14.4, 15.3);
        p.lineTo(16.5, 15.3);
        p.curveTo(18.8, 15.3, 20.5, 13.6, 20.5, 11.3);
        p.curveTo(20.5, 7, 16.7, 3.5, 12, 3.5);
        p.closePath();
        g.draw(p);
        g.fill(new java.awt.geom.Ellipse2D.Double(7, 10.5, 2.6, 2.6));
        g.fill(new java.awt.geom.Ellipse2D.Double(10.2, 6.6, 2.6, 2.6));
        g.fill(new java.awt.geom.Ellipse2D.Double(14.6, 8.2, 2.6, 2.6));
    }

    /** Sécurité: a padlock. */
    private static void lock(Graphics2D g) {
        g.draw(new java.awt.geom.RoundRectangle2D.Double(5, 10.5, 14, 10, 3, 3));
        Path2D shackle = new Path2D.Float();
        shackle.moveTo(8, 10.5); shackle.lineTo(8, 7.5);
        shackle.curveTo(8, 5, 9.8, 3.5, 12, 3.5);
        shackle.curveTo(14.2, 3.5, 16, 5, 16, 7.5); shackle.lineTo(16, 10.5);
        g.draw(shackle);
        g.draw(new java.awt.geom.Line2D.Double(12, 14.5, 12, 16.5));
    }

    private static void logout(Graphics2D g) {
        Path2D door = new Path2D.Float();
        door.moveTo(13, 4); door.lineTo(6, 4); door.curveTo(4.5, 4, 4, 4.5, 4, 6); door.lineTo(4, 18);
        door.curveTo(4, 19.5, 4.5, 20, 6, 20); door.lineTo(13, 20);
        g.draw(door);
        g.drawLine(10, 12, 20, 12);
        g.drawLine(17, 9, 20, 12); g.drawLine(20, 12, 17, 15);
    }

    /** Touch ID: nested open loops, like the ridges of a fingertip. */
    private static void fingerprint(Graphics2D g) {
        double cx = 12, cy = 13;
        double[][] arcs = {           // radius, start angle, extent (degrees, counter-clockwise from 3 o'clock)
            {9.0, 25, 130}, {9.0, 185, 45},
            {6.4, -10, 205},
            {3.8, -60, 250},
            {1.3, -80, 260},
        };
        for (double[] a : arcs) {
            double r = a[0];
            g.draw(new java.awt.geom.Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, a[1], a[2], java.awt.geom.Arc2D.OPEN));
        }
        g.draw(new java.awt.geom.Line2D.Double(cx + 1.3 * Math.cos(Math.toRadians(-80)), cy - 1.3 * Math.sin(Math.toRadians(-80)), 12.6, 20.5));
    }

}
