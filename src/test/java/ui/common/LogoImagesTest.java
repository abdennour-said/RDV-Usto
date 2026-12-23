package ui.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Logo : suppression du fond")
class LogoImagesTest {

    /** A blue circle with a white dot in its middle, on a white background (like a JPG from a website). */
    private static BufferedImage logoOnWhite() {
        BufferedImage img = new BufferedImage(200, 160, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 160);
        g.setColor(new Color(0x1F4E8C));
        g.fillOval(30, 10, 140, 140);
        g.setColor(Color.WHITE);
        g.fillOval(80, 60, 40, 40);
        g.dispose();
        return img;
    }

    @Test
    @DisplayName("Le fond blanc devient transparent")
    void backgroundRemoved() {
        BufferedImage out = LogoImages.removeBackground(logoOnWhite());
        assertEquals(0, out.getRGB(0, 0) >>> 24, "corner is transparent");
    }

    @Test
    @DisplayName("Le blanc à l'intérieur du logo est gardé")
    void whiteInsideKept() {
        BufferedImage out = LogoImages.removeBackground(logoOnWhite());
        int middle = out.getRGB(out.getWidth() / 2, out.getHeight() / 2);
        assertEquals(255, middle >>> 24, "opaque");
        assertEquals(0xFFFFFF, middle & 0xFFFFFF, "white");
    }

    @Test
    @DisplayName("Le logo est recadré au carré")
    void squared() {
        BufferedImage out = LogoImages.removeBackground(logoOnWhite());
        assertEquals(out.getWidth(), out.getHeight());
    }

    @Test
    @DisplayName("Le logo de l'application n'a plus de fond blanc")
    void shippedLogo() throws Exception {
        BufferedImage shipped = javax.imageio.ImageIO.read(getClass().getResource("/images/logo-usto.png"));
        BufferedImage out = LogoImages.removeBackground(shipped);
        assertEquals(0, out.getRGB(0, 0) >>> 24);
        assertEquals(0, out.getRGB(out.getWidth() - 1, out.getHeight() - 1) >>> 24);
    }

    @Test
    @DisplayName("Le logo prend la couleur d'accent, le blanc et la transparence restent")
    void tintedInTheAccent() {
        BufferedImage clean = LogoImages.removeBackground(logoOnWhite());
        BufferedImage blue = LogoImages.tint(clean, Theme.Accent.BLEU.deep(), Theme.Accent.BLEU.tone());
        assertEquals(0, blue.getRGB(0, 0) >>> 24, "transparent corner stays transparent");
        int middle = blue.getRGB(blue.getWidth() / 2, blue.getHeight() / 2);
        assertEquals(0xFFFFFF, middle & 0xFFFFFF, "white stays white");
        int ring = blue.getRGB(blue.getWidth() / 2, 6);
        int r = (ring >> 16) & 255, b = ring & 255;
        assertTrue(b > r, "the dark parts are now blue: " + Integer.toHexString(ring));
    }
}
