package ui.common;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import model.Service;
import java.awt.geom.RoundRectangle2D;

/**
 * A line icon for a university service. The administrator can choose it per service; when the choice is
 * "Automatique" (null) it is guessed from the name: Scolarité = graduation cap, Orientation = compass,
 * Vie étudiante = people, Relations internationales = globe, Bibliothèque = book ... anything else = building.
 * Drawn with lines (no image files), so it is sharp at every size and takes any colour.
 */
public class ServiceIcon implements Icon {
    public enum Kind {
        CAP("Diplôme"), COMPASS("Orientation"), PEOPLE("Vie étudiante"), GLOBE("International"),
        BOOK("Bibliothèque"), HEALTH("Santé"), BRIEFCASE("Carrière"), LAPTOP("Numérique"),
        SPORT("Sport"), MONEY("Finances"), BUILDING("Bâtiment");
        private final String frLabel;
        public String label() { return I18n.t(frLabel); }
        Kind(String label) { this.frLabel = label; }
    }

    /** Icons chosen by the administrator, by service id (filled when services are loaded). */
    private static final Map<Integer, Kind> CHOSEN = new ConcurrentHashMap<>();
    private static final Map<String, Kind> CHOSEN_BY_NAME = new ConcurrentHashMap<>();

    private final Kind kind;
    private final int size;
    private final Color color;

    /** @param color null = the theme's primary colour at paint time */
    public ServiceIcon(String serviceName, int size, Color color) {
        this(kindOf(serviceName), size, color);
    }

    public ServiceIcon(Kind kind, int size, Color color) {
        this.kind = kind;
        this.size = size;
        this.color = color;
    }

    /** The icon of this service: the administrator's choice, or guessed from the name. */
    public static ServiceIcon of(Service s, int size, Color color) {
        remember(s);
        return new ServiceIcon(kindFor(s), size, color);
    }

    /** For screens that only know the id and the name (appointments, requests). */
    public static ServiceIcon forService(int serviceId, String serviceName, int size, Color color) {
        return new ServiceIcon(CHOSEN.getOrDefault(serviceId, kindOf(serviceName)), size, color);
    }

    public static Kind kindFor(Service s) {
        Kind chosen = parse(s.icon());
        return chosen != null ? chosen : kindOf(s.name());
    }

    /** Remembers the administrator's choice so the screens that only know the id show it too. */
    public static void remember(Service s) {
        Kind chosen = parse(s.icon());
        if (chosen != null) {
            CHOSEN.put(s.id(), chosen);
            CHOSEN_BY_NAME.put(s.name(), chosen);
        } else {
            CHOSEN.remove(s.id());
            CHOSEN_BY_NAME.remove(s.name());
        }
    }

    /** For tables that only show the service's name. */
    public static ServiceIcon forName(String serviceName, int size, Color color) {
        return new ServiceIcon(CHOSEN_BY_NAME.getOrDefault(serviceName, kindOf(serviceName)), size, color);
    }

    /** "BOOK" -> BOOK; null, empty or unknown -> null (automatic). */
    public static Kind parse(String name) {
        if (name == null || name.isBlank()) return null;
        try { return Kind.valueOf(name); } catch (IllegalArgumentException e) { return null; }
    }

    /** Picks the drawing from words in the name (accents and capitals ignored). */
    public static Kind kindOf(String serviceName) {
        String n = Normalizer.normalize(serviceName == null ? "" : serviceName, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        if (n.contains("scolar") || n.contains("inscription") || n.contains("diplome")) return Kind.CAP;
        if (n.contains("orientation") || n.contains("insertion")) return Kind.COMPASS;
        if (n.contains("vie etudiante") || n.contains("logement") || n.contains("social")) return Kind.PEOPLE;
        if (n.contains("international") || n.contains("mobilite") || n.contains("erasmus")) return Kind.GLOBE;
        if (n.contains("biblioth") || n.contains("documentation")) return Kind.BOOK;
        if (n.contains("sante") || n.contains("medic") || n.contains("infirm")) return Kind.HEALTH;
        if (n.contains("stage") || n.contains("emploi") || n.contains("carriere")) return Kind.BRIEFCASE;
        if (n.contains("informatique") || n.contains("numerique") || n.contains("reseau")) return Kind.LAPTOP;
        if (n.contains("sport")) return Kind.SPORT;
        if (n.contains("bourse") || n.contains("financ") || n.contains("frais") || n.contains("comptab")) return Kind.MONEY;
        return Kind.BUILDING;
    }

    /** The same drawing in another colour (e.g. white on a selected chip). */
    public ServiceIcon withColor(Color c) { return new ServiceIcon(kind, size, c); }

    @Override public int getIconWidth() { return size; }
    @Override public int getIconHeight() { return size; }

    @Override public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.translate(x, y);
        g2.scale(size / 24.0, size / 24.0);              // every drawing below is on a 24 x 24 grid
        g2.setColor(color != null ? color : Theme.PRIMARY);
        g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (kind) {
            case CAP -> cap(g2);
            case COMPASS -> compass(g2);
            case PEOPLE -> people(g2);
            case GLOBE -> globe(g2);
            case BOOK -> book(g2);
            case HEALTH -> health(g2);
            case BRIEFCASE -> briefcase(g2);
            case LAPTOP -> laptop(g2);
            case SPORT -> sport(g2);
            case MONEY -> money(g2);
            default -> building(g2);
        }
        g2.dispose();
    }

    private static void cap(Graphics2D g) {
        Path2D top = new Path2D.Float();                 // the flat board, seen from the front
        top.moveTo(12, 4); top.lineTo(23, 9); top.lineTo(12, 14); top.lineTo(1, 9); top.closePath();
        g.draw(top);
        Path2D band = new Path2D.Float();                // the cap under the board
        band.moveTo(6, 11.5); band.lineTo(6, 16.5);
        band.curveTo(6, 19, 18, 19, 18, 16.5); band.lineTo(18, 11.5);
        g.draw(band);
        g.drawLine(21, 10, 21, 16);                      // tassel
        g.fill(new Ellipse2D.Float(19.8f, 15.5f, 2.4f, 2.4f));
    }

    private static void compass(Graphics2D g) {
        g.draw(new Ellipse2D.Float(2.5f, 2.5f, 19, 19));
        Path2D needle = new Path2D.Float();
        needle.moveTo(15.5, 8.5); needle.lineTo(13.4, 13.4); needle.lineTo(8.5, 15.5); needle.lineTo(10.6, 10.6); needle.closePath();
        g.fill(needle);
        g.fill(new Ellipse2D.Float(11, 11, 2, 2));
    }

    private static void people(Graphics2D g) {
        g.draw(new Ellipse2D.Float(5.5f, 4, 6, 6));     // front person
        Path2D body = new Path2D.Float();
        body.moveTo(2.5, 20); body.curveTo(2.5, 15, 5.5, 13, 8.5, 13); body.curveTo(11.5, 13, 14.5, 15, 14.5, 20);
        g.draw(body);
        g.draw(new Ellipse2D.Float(14, 5, 5, 5));       // person behind
        Path2D back = new Path2D.Float();
        back.moveTo(16, 13.2); back.curveTo(19, 13, 21.5, 15, 21.5, 19);
        g.draw(back);
    }

    private static void globe(Graphics2D g) {
        g.draw(new Ellipse2D.Float(2.5f, 2.5f, 19, 19));
        g.draw(new Ellipse2D.Float(8, 2.5f, 8, 19));     // meridian
        g.drawLine(3, 12, 21, 12);                       // equator
        Path2D lat = new Path2D.Float();
        lat.moveTo(4.5, 7.5); lat.curveTo(9, 9, 15, 9, 19.5, 7.5);
        lat.moveTo(4.5, 16.5); lat.curveTo(9, 15, 15, 15, 19.5, 16.5);
        g.draw(lat);
    }

    private static void building(Graphics2D g) {
        Path2D roof = new Path2D.Float();
        roof.moveTo(2, 9); roof.lineTo(12, 3); roof.lineTo(22, 9); roof.closePath();
        g.draw(roof);
        for (int x : new int[]{5, 10, 14, 19}) g.drawLine(x, 11, x, 18);   // columns
        g.drawLine(3, 18, 21, 18);                       // base
        g.drawLine(2, 21, 22, 21);                       // step
    }

    private static void book(Graphics2D g) {                // open book
        Path2D left = new Path2D.Float();
        left.moveTo(12, 6.5); left.curveTo(9.5, 4.8, 6, 4.5, 2.5, 5); left.lineTo(2.5, 18.5);
        left.curveTo(6, 18, 9.5, 18.3, 12, 20);
        Path2D right = new Path2D.Float();
        right.moveTo(12, 6.5); right.curveTo(14.5, 4.8, 18, 4.5, 21.5, 5); right.lineTo(21.5, 18.5);
        right.curveTo(18, 18, 14.5, 18.3, 12, 20);
        g.draw(left); g.draw(right);
        g.drawLine(12, 7, 12, 20);
    }

    private static void health(Graphics2D g) {              // medical cross in a rounded square
        g.draw(new RoundRectangle2D.Float(3, 3, 18, 18, 6, 6));
        Path2D cross = new Path2D.Float();
        cross.moveTo(10, 7); cross.lineTo(14, 7); cross.lineTo(14, 10); cross.lineTo(17, 10); cross.lineTo(17, 14);
        cross.lineTo(14, 14); cross.lineTo(14, 17); cross.lineTo(10, 17); cross.lineTo(10, 14); cross.lineTo(7, 14);
        cross.lineTo(7, 10); cross.lineTo(10, 10); cross.closePath();
        g.draw(cross);
    }

    private static void briefcase(Graphics2D g) {
        g.draw(new RoundRectangle2D.Float(2.5f, 7, 19, 13, 4, 4));
        Path2D handle = new Path2D.Float();
        handle.moveTo(8.5, 7); handle.lineTo(8.5, 5); handle.curveTo(8.5, 4, 9, 3.5, 10, 3.5); handle.lineTo(14, 3.5);
        handle.curveTo(15, 3.5, 15.5, 4, 15.5, 5); handle.lineTo(15.5, 7);
        g.draw(handle);
        g.drawLine(3, 12, 21, 12);
        g.drawLine(12, 11, 12, 13);
    }

    private static void laptop(Graphics2D g) {
        g.draw(new RoundRectangle2D.Float(4.5f, 5, 15, 10.5f, 2.5f, 2.5f));
        Path2D base = new Path2D.Float();
        base.moveTo(2, 18.5); base.lineTo(22, 18.5); base.curveTo(22, 19.6, 21.2, 20.3, 20, 20.3);
        base.lineTo(4, 20.3); base.curveTo(2.8, 20.3, 2, 19.6, 2, 18.5);
        g.draw(base);
    }

    private static void sport(Graphics2D g) {               // ball
        g.draw(new java.awt.geom.Ellipse2D.Float(3, 3, 18, 18));
        Path2D seams = new Path2D.Float();
        seams.moveTo(3.5, 10); seams.curveTo(9, 11, 15, 11, 20.5, 10);
        seams.moveTo(3.5, 14); seams.curveTo(9, 13, 15, 13, 20.5, 14);
        seams.moveTo(12, 3); seams.curveTo(9, 8, 9, 16, 12, 21);
        g.draw(seams);
    }

    private static void money(Graphics2D g) {               // banknote
        g.draw(new RoundRectangle2D.Float(2.5f, 6, 19, 12, 3, 3));
        g.draw(new java.awt.geom.Ellipse2D.Float(9, 9, 6, 6));
        g.fill(new java.awt.geom.Ellipse2D.Float(5, 11, 2, 2));
        g.fill(new java.awt.geom.Ellipse2D.Float(17, 11, 2, 2));
    }
}
