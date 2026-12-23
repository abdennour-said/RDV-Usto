package ui.common;


import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;

/**
 * Small painted charts shared by the statistics pages: a ring (share of each part), horizontal bars
 * (a ranking) and vertical bars (a series over time, with a highlighted bar and hover values).
 * Each is a JPanel, so it has a spoken name that lists its values.
 */
public final class Charts {
    private Charts() { }

    private static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g2;
    }

    /** A ring: one arc per part, the total (or a chosen text) in the middle, and a legend beside it. */
    public static final class Ring extends JPanel {
        private String[] names = new String[0];
        private int[] values = new int[0];
        private Color[] colors = new Color[0];
        private String center = "", caption = "";

        public Ring() {
            setOpaque(false);
            setPreferredSize(new Dimension(320, 170));
        }

        public void setData(String[] names, int[] values, Color[] colors, String center, String caption) {
            this.names = names;
            this.values = values;
            this.colors = colors;
            this.center = center;
            this.caption = caption;
            StringBuilder spoken = new StringBuilder(caption + " " + center);
            for (int i = 0; i < names.length; i++) spoken.append(", ").append(names[i]).append(" ").append(values[i]);
            getAccessibleContext().setAccessibleName(spoken.toString());
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            boolean rtl = !getComponentOrientation().isLeftToRight();
            int size = Math.min(getHeight() - 8, 150);
            int ringX = rtl ? getWidth() - size - 4 : 4, ringY = (getHeight() - size) / 2;
            int stroke = 16;
            int total = 0;
            for (int v : values) total += v;
            g2.setStroke(new BasicStroke(stroke, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
            g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
            int in = stroke / 2;
            g2.drawOval(ringX + in, ringY + in, size - stroke, size - stroke);
            if (total > 0) {
                double start = 90;
                for (int i = 0; i < values.length; i++) {
                    if (values[i] == 0) continue;
                    double extent = -360.0 * values[i] / total;
                    double gap = values.length > 1 ? Math.min(3, Math.abs(extent) / 3) : 0;   // a hairline gap between parts
                    g2.setColor(colors[i]);
                    g2.draw(new Arc2D.Double(ringX + in, ringY + in, size - stroke, size - stroke,
                            start - gap / 2, extent + gap, Arc2D.OPEN));
                    start += extent;
                }
            }
            g2.setColor(Theme.DARK);
            g2.setFont(Theme.font(Font.BOLD, 26));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(center, ringX + (size - fm.stringWidth(center)) / 2, ringY + size / 2 + 6);
            g2.setColor(Theme.MUTED);
            g2.setFont(Theme.font(Font.PLAIN, 11));
            fm = g2.getFontMetrics();
            g2.drawString(caption, ringX + (size - fm.stringWidth(caption)) / 2, ringY + size / 2 + 24);

            // legend
            int lx = rtl ? 8 : ringX + size + 22, lw = getWidth() - size - 34;
            int rowH = 26, ly = (getHeight() - names.length * rowH) / 2 + 16;
            for (int i = 0; i < names.length; i++) {
                int y = ly + i * rowH;
                g2.setColor(colors[i]);
                int dot = rtl ? lx + lw - 10 : lx;
                g2.fillOval(dot, y - 9, 10, 10);
                g2.setColor(Theme.DARK);
                g2.setFont(Theme.font(Font.PLAIN, 13));
                fm = g2.getFontMetrics();
                String pct = total == 0 ? "—" : Math.round(100f * values[i] / total) + " %";
                g2.setFont(Theme.font(Font.BOLD, 13));
                FontMetrics bm = g2.getFontMetrics();
                if (rtl) {
                    g2.drawString(pct, lx, y);
                    g2.setFont(Theme.font(Font.PLAIN, 13));
                    g2.drawString(names[i], dot - 8 - fm.stringWidth(names[i]), y);
                } else {
                    g2.drawString(pct, lx + lw - bm.stringWidth(pct), y);
                    g2.setFont(Theme.font(Font.PLAIN, 13));
                    g2.drawString(names[i], lx + 18, y);
                }
            }
            g2.dispose();
        }
    }

    /** Horizontal bars: a label, a bar as long as its share of the largest value, and the value. */
    public static final class HBars extends JPanel {
        private String[] names = new String[0];
        private int[] values = new int[0];
        private int best = -1;

        private final int labelW;

        public HBars() { this(64); }

        /** @param labelW the width kept for the names (service names need more than hours) */
        public HBars(int labelW) {
            this.labelW = labelW;
            setOpaque(false);
        }

        public void setData(String[] names, int[] values) {
            this.names = names;
            this.values = values;
            best = -1;
            int max = 0;
            for (int i = 0; i < values.length; i++) if (values[i] > max) { max = values[i]; best = i; }
            setPreferredSize(new Dimension(300, Math.max(60, names.length * 30)));
            StringBuilder spoken = new StringBuilder();
            for (int i = 0; i < names.length; i++) spoken.append(names[i]).append(" ").append(values[i]).append(", ");
            getAccessibleContext().setAccessibleName(spoken.toString());
            revalidate();
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            boolean rtl = !getComponentOrientation().isLeftToRight();
            int max = 1;
            for (int v : values) max = Math.max(max, v);
            int valueW = 34, w = getWidth(), barArea = Math.max(10, w - labelW - valueW - 8);
            g2.setFont(Theme.font(Font.PLAIN, 12));
            FontMetrics fm = g2.getFontMetrics();
            for (int i = 0; i < names.length; i++) {
                int y = i * 30;
                int bw = values[i] == 0 ? 0 : Math.max(6, (int) Math.round((double) values[i] / max * barArea));
                int track = rtl ? valueW + 4 : labelW;
                g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
                g2.fillRoundRect(track, y + 8, barArea, 12, 12, 12);
                g2.setColor(i == best ? Theme.ACCENT : new Color(Theme.ACCENT.getRed(), Theme.ACCENT.getGreen(), Theme.ACCENT.getBlue(), 110));
                if (bw > 0) g2.fillRoundRect(rtl ? track + barArea - bw : track, y + 8, bw, 12, 12, 12);
                g2.setColor(Theme.MUTED);
                g2.setFont(Theme.font(Font.PLAIN, 12));
                if (rtl) g2.drawString(names[i], w - fm.stringWidth(names[i]), y + 19);
                else g2.drawString(names[i], 0, y + 19);
                g2.setColor(Theme.DARK);
                g2.setFont(Theme.font(Font.BOLD, 12));
                String v = String.valueOf(values[i]);
                FontMetrics bm = g2.getFontMetrics();
                if (rtl) g2.drawString(v, valueW - bm.stringWidth(v), y + 19);
                else g2.drawString(v, w - bm.stringWidth(v), y + 19);
            }
            g2.dispose();
        }
    }

    /** Vertical bars with light grid lines; one bar can be highlighted (today), hover shows its value. */
    public static final class Bars extends JPanel {
        private String[] labels = new String[0];
        private int[] values = new int[0];
        private int highlight = -1, hover = -1;
        private String emptyText = "";

        public Bars() {
            setOpaque(false);
            setPreferredSize(new Dimension(400, 260));
            setMinimumSize(new Dimension(200, 180));
            addMouseMotionListener(new MouseAdapter() {
                @Override public void mouseMoved(MouseEvent e) {
                    int n = values.length;
                    int h = n == 0 ? -1 : Math.min(n - 1, Math.max(0, e.getX() * n / Math.max(1, getWidth())));
                    if (!getComponentOrientation().isLeftToRight() && h >= 0) h = n - 1 - h;
                    if (h != hover) { hover = h; repaint(); }
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override public void mouseExited(MouseEvent e) { hover = -1; repaint(); }
            });
        }

        public void setData(String[] labels, int[] values, int highlight, String emptyText) {
            this.labels = labels;
            this.values = values;
            this.highlight = highlight;
            this.emptyText = emptyText;
            StringBuilder spoken = new StringBuilder();
            for (int i = 0; i < labels.length; i++) spoken.append(labels[i]).append(" ").append(values[i]).append(", ");
            getAccessibleContext().setAccessibleName(spoken.toString());
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            int n = values.length;
            if (n == 0) return;
            Graphics2D g2 = smooth(g);
            boolean rtl = !getComponentOrientation().isLeftToRight();
            int w = getWidth(), h = getHeight();
            int labelH = 28, topPad = 24;
            int plotH = Math.max(10, h - labelH - topPad);
            int base = topPad + plotH;
            int max = 0;
            for (int v : values) max = Math.max(max, v);
            int step = Math.max(1, (int) Math.ceil(max / 4.0));
            int top = Math.max(4, step * 4);
            g2.setFont(Theme.font(Font.PLAIN, 11));
            for (int k = 0; k <= 4; k++) {                        // grid lines
                int y = base - k * plotH / 4;
                g2.setColor(k == 0 ? Theme.BORDER : new Color(Theme.BORDER.getRed(), Theme.BORDER.getGreen(), Theme.BORDER.getBlue(), 110));
                g2.drawLine(0, y, w, y);
            }
            int slot = w / n;
            int barW = Math.min(52, (int) (slot * 0.46));
            for (int idx = 0; idx < n; idx++) {
                int i = rtl ? n - 1 - idx : idx;
                int bh = values[i] == 0 ? 0 : Math.max(6, (int) Math.round((double) values[i] / top * plotH));
                int x = idx * slot + (slot - barW) / 2;
                boolean on = i == highlight || i == hover;
                if (bh > 0) {
                    g2.setColor(on ? Theme.PRIMARY : new Color(Theme.ACCENT.getRed(), Theme.ACCENT.getGreen(), Theme.ACCENT.getBlue(), 150));
                    g2.fillRoundRect(x, base - bh, barW, bh, 10, 10);
                    g2.fillRect(x, base - Math.min(bh, 6), barW, Math.min(bh, 6));   // square foot on the axis
                }
                if (values[i] > 0 || on) {
                    g2.setFont(Theme.font(Font.BOLD, 12));
                    g2.setColor(Theme.DARK);
                    FontMetrics fm = g2.getFontMetrics();
                    String v = String.valueOf(values[i]);
                    g2.drawString(v, x + (barW - fm.stringWidth(v)) / 2, base - bh - 7);
                }
                g2.setFont(Theme.font(i == highlight ? Font.BOLD : Font.PLAIN, 12));
                g2.setColor(i == highlight ? Theme.PRIMARY_TEXT : Theme.MUTED);
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(labels[i], x + (barW - fm.stringWidth(labels[i])) / 2, base + 19);
            }
            if (max == 0 && !emptyText.isEmpty()) {
                g2.setFont(Theme.font(Font.PLAIN, 14));
                g2.setColor(Theme.MUTED);
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(emptyText, (w - fm.stringWidth(emptyText)) / 2, topPad + plotH / 2);
            }
            g2.dispose();
        }
    }
}
