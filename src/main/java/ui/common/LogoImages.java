package ui.common;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;

/**
 * Logo pictures without their background. A logo saved on a white (or any flat) background shows that
 * background as a box in dark mode; here the background is found from the picture's edges (a flood fill
 * from the border, so a white inside the logo stays), made transparent, and the edge pixels are softened
 * so the outline stays smooth. The picture is then trimmed and centred in a square.
 */
public final class LogoImages {
    private LogoImages() {}

    private static final int SAME = 48;       // colour distance still counted as background
    private static final int EDGE = 110;      // up to here, an edge pixel is partly transparent

    /** The picture with its flat background made transparent (unchanged when it already has a transparent one). */
    public static BufferedImage removeBackground(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        int[] px = img.getRGB(0, 0, w, h, null, 0, w);

        // already transparent around: nothing to do
        int clearCorners = 0;
        for (int i : new int[]{0, w - 1, (h - 1) * w, h * w - 1}) if ((px[i] >>> 24) < 16) clearCorners++;
        if (clearCorners >= 3) return square(img);

        int bg = average(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1]);
        boolean[] back = new boolean[w * h];
        ArrayDeque<Integer> todo = new ArrayDeque<>();
        for (int x = 0; x < w; x++) { seed(px, back, todo, x, bg); seed(px, back, todo, (h - 1) * w + x, bg); }
        for (int y = 0; y < h; y++) { seed(px, back, todo, y * w, bg); seed(px, back, todo, y * w + w - 1, bg); }
        while (!todo.isEmpty()) {
            int i = todo.poll(), x = i % w, y = i / w;
            if (x > 0) seed(px, back, todo, i - 1, bg);
            if (x < w - 1) seed(px, back, todo, i + 1, bg);
            if (y > 0) seed(px, back, todo, i - w, bg);
            if (y < h - 1) seed(px, back, todo, i + w, bg);
        }
        int[] out = px.clone();
        for (int i = 0; i < px.length; i++) {
            if (back[i]) {
                out[i] = 0;
                continue;
            }
            // a pixel touching the background: partly transparent, with the background colour taken out of it
            int x = i % w, y = i / w;
            boolean edge = (x > 0 && back[i - 1]) || (x < w - 1 && back[i + 1]) || (y > 0 && back[i - w]) || (y < h - 1 && back[i + w]);
            if (!edge) continue;
            double d = distance(px[i], bg);
            if (d >= EDGE) continue;
            double a = Math.max(0.05, (d - SAME) / (EDGE - SAME));
            out[i] = unblend(px[i], bg, a);
        }
        img.setRGB(0, 0, w, h, out, 0, w);
        return square(img);
    }

    private static void seed(int[] px, boolean[] back, ArrayDeque<Integer> todo, int i, int bg) {
        if (back[i] || distance(px[i], bg) > SAME) return;
        back[i] = true;
        todo.add(i);
    }

    private static double distance(int a, int b) {
        int dr = ((a >> 16) & 255) - ((b >> 16) & 255), dg = ((a >> 8) & 255) - ((b >> 8) & 255), db = (a & 255) - (b & 255);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    private static int average(int... c) {
        int r = 0, g = 0, b = 0;
        for (int x : c) { r += (x >> 16) & 255; g += (x >> 8) & 255; b += x & 255; }
        return (r / c.length << 16) | (g / c.length << 8) | (b / c.length);
    }

    /** The colour the pixel would have without the background mixed in, at opacity {@code a}. */
    private static int unblend(int c, int bg, double a) {
        int[] ch = new int[3];
        for (int k = 0; k < 3; k++) {
            int shift = 16 - 8 * k;
            double v = (((c >> shift) & 255) - ((bg >> shift) & 255) * (1 - a)) / a;
            ch[k] = (int) Math.max(0, Math.min(255, Math.round(v)));
        }
        return ((int) Math.round(a * 255) << 24) | (ch[0] << 16) | (ch[1] << 8) | ch[2];
    }

    /** Trims the transparent margins and centres the logo in a square (a round logo stays round when scaled). */
    public static BufferedImage square(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight(), minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if ((img.getRGB(x, y) >>> 24) > 8) {
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            }
        }
        if (maxX < 0) return img;
        int cw = maxX - minX + 1, ch = maxY - minY + 1, side = Math.max(cw, ch);
        BufferedImage sq = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sq.createGraphics();
        g.drawImage(img, (side - cw) / 2 - minX, (side - ch) / 2 - minY, null);
        g.dispose();
        return sq;
    }

    /** A smooth, high-quality scale (the logo is drawn small in the top bar and the footer). */
    public static BufferedImage scale(BufferedImage src, int size) {
        BufferedImage cur = src;
        int s = Math.max(cur.getWidth(), cur.getHeight());
        while (s / 2 >= size) {                            // halve step by step: no jagged edges
            s /= 2;
            cur = draw(cur, s);
        }
        return draw(cur, size);
    }

    private static BufferedImage draw(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(src, 0, 0, size, size, null);
        g.dispose();
        return out;
    }

    /** A copy in 32-bit colour with transparency (a JPG or a GIF becomes editable). */
    public static BufferedImage argb(BufferedImage src) {
        BufferedImage img = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return img;
    }

    /** PNG bytes of the picture, at most {@code max} pixels wide (a logo does not need more). */
    public static byte[] png(BufferedImage img, int max) throws java.io.IOException {
        BufferedImage out = Math.max(img.getWidth(), img.getHeight()) > max ? scale(square(img), max) : img;
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(out, "png", bytes);
        return bytes.toByteArray();
    }

    /**
     * The same logo in another colour family: every pixel keeps its lightness and transparency, but takes
     * the colour at that lightness on a scale from {@code deep} (the darkest parts, like the ring) through a
     * pale tint of {@code tone} (the light disc) to white (white stays white). Meant for a one-colour logo.
     */
    public static BufferedImage tint(BufferedImage src, int deep, int tone) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = argb(src).getRGB(0, 0, w, h, null, 0, w);
        int pale = mix(tone, 0xFFFFFF, 0.80);
        double lDeep = lum(deep), lPale = lum(pale);
        // the original logo's own dark and light (brown ring, beige disc): the scale is mapped onto them
        double dark = 0.20, light = 0.86;
        for (int i = 0; i < px.length; i++) {
            int a = px[i] >>> 24;
            if (a == 0) continue;
            double l = lum(px[i] & 0xFFFFFF);
            int c;
            if (l <= dark) c = mix(0x000000, deep, Math.max(0, l / dark));                     // shadows: deeper still
            else if (l <= light) c = mix(deep, pale, (l - dark) / (light - dark));
            else c = mix(pale, 0xFFFFFF, Math.min(1, (l - light) / (1 - light)));
            px[i] = (a << 24) | c;
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, w, h, px, 0, w);
        return out;
    }

    private static double lum(int rgb) {
        return (0.2126 * ((rgb >> 16) & 255) + 0.7152 * ((rgb >> 8) & 255) + 0.0722 * (rgb & 255)) / 255.0;
    }

    private static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
