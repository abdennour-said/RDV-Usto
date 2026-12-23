package ui.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.*;

/** WCAG contrast (4.5:1 for text, 3:1 for field borders) in every theme and every accent colour. */
@DisplayName("Contraste des couleurs (WCAG)")
class ThemeContrastTest {

    private static void atLeast(double min, Color text, Color bg, String what, Theme.Mode m, Theme.Accent a) {
        double r = Theme.contrast(text.getRGB(), bg.getRGB());
        assertTrue(r >= min, String.format("%s %s: %s = %.2f, need %.1f", m, a, what, r, min));
    }

    @Test
    @DisplayName("Textes lisibles et bordures visibles dans tous les thèmes")
    void allThemes() {
        for (Theme.Mode m : Theme.Mode.values()) {
            for (Theme.Accent a : Theme.Accent.values()) {
                Theme.apply(m, a);
                atLeast(4.5, Theme.DARK, Theme.CREAM, "text on page", m, a);
                atLeast(4.5, Theme.DARK, Theme.SURFACE, "text on card", m, a);
                atLeast(4.5, Theme.MUTED, Theme.SURFACE, "grey text on card", m, a);
                atLeast(4.5, Theme.MUTED, Theme.CREAM, "grey text on page", m, a);
                atLeast(4.5, Theme.PRIMARY_TEXT, Theme.SURFACE, "accent text on card", m, a);
                atLeast(4.5, Theme.PRIMARY_TEXT, Theme.PEACH, "accent text on chip", m, a);
                atLeast(4.5, Color.WHITE, Theme.PRIMARY, "white on button", m, a);
                atLeast(4.5, Color.WHITE, Theme.GRADIENT_END, "white on banner", m, a);
                atLeast(4.5, Theme.ERROR, Theme.SURFACE, "error text", m, a);
                atLeast(4.5, Theme.SUCCESS, Theme.SUCCESS_BG, "success chip", m, a);
                atLeast(3.0, Theme.FIELD_BORDER, Theme.SURFACE, "field border", m, a);
            }
        }
    }
}
