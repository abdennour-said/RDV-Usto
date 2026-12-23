package ui.common;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.List;

/**
 * A round profile picture: the user's photo when there is one, otherwise their initials on a coloured disc.
 * Works anywhere, including inside table cells (the table is repainted once the photos are loaded).
 */
public class AvatarView extends JComponent {
    private final int userId;
    private final String initials;
    private final Color fill;
    private final Color text;
    private boolean ring;

    /** Initials on the soft fill (lists, cards). */
    public AvatarView(int userId, String fullName, int size) {
        this(userId, fullName, size, Theme.SOFT, Theme.DARK);
    }

    public AvatarView(int userId, String fullName, int size, Color fill, Color text) {
        this.userId = userId;
        this.initials = initials(fullName);
        this.fill = fill;
        this.text = text;
        Dimension d = new Dimension(size, size);
        setPreferredSize(d);
        setMinimumSize(d);
        setMaximumSize(d);
        setOpaque(false);
        getAccessibleContext().setAccessibleName(I18n.t("Photo de ") + fullName);
        Avatars.register(this);
        Avatars.load(List.of(userId), null);
    }

    /** A plain JComponent has no accessibility description: give it one, read as an image ("Photo de …"). */
    @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override public javax.accessibility.AccessibleRole getAccessibleRole() {
                    return javax.accessibility.AccessibleRole.ICON;
                }
            };
        }
        return accessibleContext;
    }

    /** Draws a thin ring around the picture (used on the large picture of the account page). */
    public AvatarView withRing() {
        ring = true;
        return this;
    }

    public static String initials(String name) {
        String[] parts = name == null ? new String[0] : name.trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) return "?";
        String a = parts[0].substring(0, 1);
        String b = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (a + b).toUpperCase();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        int s = Math.min(getWidth(), getHeight());
        int x = (getWidth() - s) / 2, y = (getHeight() - s) / 2;

        BufferedImage photo = Avatars.get(userId);
        if (photo != null) {
            g2.setClip(new Ellipse2D.Float(x, y, s, s));
            g2.drawImage(photo, x, y, s, s, null);
            g2.setClip(null);
        } else {
            g2.setColor(fill);
            g2.fillOval(x, y, s, s);
            g2.setColor(text);
            g2.setFont(Theme.font(Font.BOLD, Math.max(10, Math.round(s * 0.38f))));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(initials, x + (s - fm.stringWidth(initials)) / 2, y + Theme.baseline(fm, s));
        }
        if (ring) {
            g2.setColor(Theme.WARM_BORDER);
            g2.setStroke(new BasicStroke(2f));
            g2.drawOval(x + 1, y + 1, s - 3, s - 3);
        }
        g2.dispose();
    }
}
