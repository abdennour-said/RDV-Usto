package ui.common;

import model.AppointmentStatus;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

public class StatusChip extends JComponent {
    private final String text;
    private final Color bg, fg;

    public StatusChip(AppointmentStatus s) {
        this(s.label(), background(s), foreground(s));
    }

    public StatusChip(String text, Color bg, Color fg) {
        this.text = text;
        this.bg = bg;
        this.fg = fg;
        setFont(Theme.font(Font.BOLD, 12));
        setOpaque(false);
    }

    private static Color background(AppointmentStatus s) {
        return switch (s) {
            case PENDING     -> Theme.WARNING_BG;
            case CONFIRMED   -> Theme.SUCCESS_BG;      // green everywhere (as in the reports and the student's list)
            case IN_PROGRESS -> Theme.PRIMARY;
            case DONE        -> Theme.SUCCESS_BG;
            case ABSENT      -> Theme.ERROR_BG;
            case CANCELLED   -> Theme.NEUTRAL_BG;
        };
    }

    private static Color foreground(AppointmentStatus s) {
        return switch (s) {
            case PENDING     -> Theme.WARNING;
            case CONFIRMED   -> Theme.SUCCESS;
            case IN_PROGRESS -> Color.WHITE;
            case DONE        -> Theme.SUCCESS;
            case ABSENT      -> Theme.ERROR;
            case CANCELLED   -> Theme.MUTED;
        };
    }

    @Override public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        return new Dimension(fm.stringWidth(text) + 24, fm.getHeight() + 10);
    }
    @Override public Dimension getMaximumSize() { return getPreferredSize(); }
    @Override public Dimension getMinimumSize() { return getPreferredSize(); }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setColor(bg);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
        g2.setColor(fg);
        g2.setFont(getFont());
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2,
                Theme.baseline(fm, getHeight()));
        g2.dispose();
    }
}