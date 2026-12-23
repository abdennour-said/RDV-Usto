package ui.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The QR code of the receipt. The codes it makes were also read back with the QR reader of macOS
 * (versions 1 to 6); here: its shape follows the standard.
 */
@DisplayName("QR code du justificatif")
class QrCodeTest {

    @Test
    void aReceiptCodeFitsTheSmallestQrCode() {
        boolean[][] m = QrCode.encode("K7QF-9MZD-2XAB");
        assertEquals(21, m.length, "version 1: 21 × 21 modules");
        assertEquals(21, m[0].length);
    }

    @Test
    void theThreeCornerSquaresAreThere() {
        boolean[][] m = QrCode.encode("K7QF-9MZD-2XAB");
        int n = m.length;
        for (int[] c : new int[][]{{3, 3}, {n - 4, 3}, {3, n - 4}}) {
            assertTrue(m[c[1]][c[0]], "dark centre");
            assertFalse(m[c[1] + 2][c[0]], "light ring");
            assertTrue(m[c[1] + 3][c[0]], "dark border");
        }
        assertTrue(m[n - 8][8], "the module that is always dark");
    }

    @Test
    void theFormatBitsAreWrittenTwiceTheSame() {
        boolean[][] m = QrCode.encode("Hello RDV USTO 2026 test");
        int n = m.length;
        StringBuilder a = new StringBuilder(), b = new StringBuilder();
        for (int i = 0; i <= 5; i++) a.append(m[i][8] ? 1 : 0);
        a.append(m[7][8] ? 1 : 0).append(m[8][8] ? 1 : 0).append(m[8][7] ? 1 : 0);
        for (int i = 9; i < 15; i++) a.append(m[8][14 - i] ? 1 : 0);
        for (int i = 0; i < 8; i++) b.append(m[8][n - 1 - i] ? 1 : 0);
        for (int i = 8; i < 15; i++) b.append(m[n - 15 + i][8] ? 1 : 0);
        assertEquals(a.toString(), b.toString());
    }

    @Test
    void longerTextsUseBiggerVersionsAndTooLongIsRefused() {
        assertEquals(25, QrCode.encode("x".repeat(20)).length, "version 2");
        assertEquals(41, QrCode.encode("x".repeat(100)).length, "version 6");
        assertThrows(IllegalArgumentException.class, () -> QrCode.encode("x".repeat(200)));
    }

    @Test
    void theSameTextAlwaysGivesTheSameCode() {
        assertArrayEquals(QrCode.encode("ALGY-SR2W-M7CG"), QrCode.encode("ALGY-SR2W-M7CG"));
    }
}
