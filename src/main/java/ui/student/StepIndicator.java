package ui.student;

import ui.common.I18n;
import ui.common.Theme;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

public class StepIndicator extends JComponent {
    private static String[] LABELS() { return new String[]{I18n.t("Choisir un service"), I18n.t("Date et horaire"), I18n.t("Détails de la demande"), I18n.t("Confirmation")}; }   // translated each time (language can change)
    private int current = 0;

    public StepIndicator() {
        setPreferredSize(new Dimension(100, 44));
        setMinimumSize(new Dimension(0, 44));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
    }

    public void setCurrent(int index) {
        this.current = index;
        repaint();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int n = LABELS().length;
        int seg = getWidth() / n;
        int d = 30;
        int y = (getHeight() - d) / 2;
        boolean rtl = !getComponentOrientation().isLeftToRight();   // Arabic: step 1 on the right
        int w = getWidth();

        for (int i = 0; i < n; i++) {
            int x = rtl ? w - i * seg - d : i * seg;                   // the step's circle
            boolean done = i < current;
            boolean active = i == current;

            g2.setColor(done || active ? Theme.PRIMARY : Theme.SOFT);
            g2.fillOval(x, y, d, d);

            if (done) { // check mark
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(x + 9, y + 15, x + 13, y + 19);
                g2.drawLine(x + 13, y + 19, x + 21, y + 11);
            } else {      // step number
                g2.setFont(Theme.font(Font.BOLD, 13));
                g2.setColor(active ? Color.WHITE : Theme.MUTED);
                FontMetrics nm = g2.getFontMetrics();
                String num = String.valueOf(i + 1);
                g2.drawString(num, x + (d - nm.stringWidth(num)) / 2,
                        y + Theme.baseline(nm, d));
            }

            g2.setFont(Theme.font(active ? Font.BOLD : Font.PLAIN, 14));
            g2.setColor(active || done ? Theme.DARK : Theme.MUTED);
            FontMetrics fm = g2.getFontMetrics();
            int textW = fm.stringWidth(LABELS()[i]);
            int tx = rtl ? x - 10 - textW : x + d + 10;
            g2.drawString(LABELS()[i], tx, y + Theme.baseline(fm, d));

            if (i < n - 1) { // line to the next step
                int lx1 = rtl ? w - (i + 1) * seg + 14 : tx + textW + 14;
                int lx2 = rtl ? tx - 14 : x + seg - 14;
                if (lx2 > lx1) {
                    g2.setColor(done ? Theme.PRIMARY : Theme.BORDER);
                    g2.setStroke(new BasicStroke(2f));
                    g2.drawLine(lx1, y + d / 2, lx2, y + d / 2);
                }
            }
        }
        g2.dispose();
    }
}