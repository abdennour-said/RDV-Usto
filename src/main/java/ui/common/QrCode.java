package ui.common;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.nio.charset.StandardCharsets;

/**
 * A small QR code maker (no library needed): a short text in "byte" mode, error correction level M
 * (about 15 % of the code may be damaged or dirty and it still reads), versions 1 to 6 (up to 106
 * characters, much more than the 14 of a receipt code).
 *
 * It follows the QR standard (ISO/IEC 18004) step by step: the bits of the text, Reed-Solomon error
 * correction, the fixed patterns (three corner squares, timing lines, alignment square), the data in a
 * zig-zag, then the best of the 8 masks (the one that avoids large plain areas) and the format bits.
 */
public final class QrCode {
    private QrCode() {}

    // level M, versions 1..6 (index 0 unused): total codewords, error-correction codewords per block, blocks
    private static final int[] TOTAL = {0, 26, 44, 70, 100, 134, 172};
    private static final int[] ECC_PER_BLOCK = {0, 10, 16, 26, 18, 24, 16};
    private static final int[] BLOCKS = {0, 1, 1, 1, 2, 2, 4};
    private static final int[] ALIGN = {0, 0, 18, 22, 26, 30, 34};   // second alignment position (none for version 1)

    /** The modules of the code (true = dark), without the white margin. */
    public static boolean[][] encode(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version = 1;
        while (version <= 6 && 4 + 8 + 8 * data.length > dataCodewords(version) * 8) version++;
        if (version > 6) throw new IllegalArgumentException("Text too long for a small QR code: " + text.length());
        int size = version * 4 + 17;
        boolean[][] modules = new boolean[size][size];         // [y][x]
        boolean[][] function = new boolean[size][size];
        drawFunctionPatterns(modules, function, version);
        drawCodewords(modules, function, addErrorCorrection(dataBits(data, version), version));

        int bestMask = 0;
        long bestPenalty = Long.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            applyMask(modules, function, mask);
            drawFormatBits(modules, function, mask);
            long p = penalty(modules);
            if (p < bestPenalty) {
                bestPenalty = p;
                bestMask = mask;
            }
            applyMask(modules, function, mask);              // XOR again: undone
        }
        applyMask(modules, function, bestMask);
        drawFormatBits(modules, function, bestMask);
        return modules;
    }

    /** Draws the code as a black-on-white square of {@code side} points at (x, y), white margin included. */
    public static void draw(Graphics2D g, boolean[][] m, float x, float y, float side) {
        int n = m.length, quiet = 2;                          // 2 modules of white around (the paper is white too)
        float cell = side / (n + 2 * quiet);
        g.setColor(Color.WHITE);
        g.fill(new Rectangle2D.Float(x, y, side, side));
        g.setColor(Color.BLACK);
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                if (m[r][c]) g.fill(new Rectangle2D.Float(x + (c + quiet) * cell, y + (r + quiet) * cell, cell + 0.05f, cell + 0.05f));
            }
        }
    }

    // ---------------------------------------------------------------- data
    private static int dataCodewords(int v) { return TOTAL[v] - ECC_PER_BLOCK[v] * BLOCKS[v]; }

    /** Mode "byte", length, the bytes, then the end mark and the padding bytes 0xEC 0x11. */
    private static byte[] dataBits(byte[] data, int version) {
        int capacity = dataCodewords(version);
        BitWriter bits = new BitWriter();
        bits.put(0b0100, 4);
        bits.put(data.length, 8);
        for (byte b : data) bits.put(b & 0xFF, 8);
        bits.put(0, Math.min(4, capacity * 8 - bits.length));
        bits.put(0, (8 - bits.length % 8) % 8);
        for (int pad = 0xEC; bits.length < capacity * 8; pad ^= 0xEC ^ 0x11) bits.put(pad, 8);
        return bits.toBytes();
    }

    /** Splits the data in blocks, adds each block's Reed-Solomon codewords, and interleaves them. */
    private static byte[] addErrorCorrection(byte[] data, int version) {
        int blocks = BLOCKS[version], ecc = ECC_PER_BLOCK[version];
        int per = data.length / blocks;                       // all blocks have the same length for these versions
        byte[] divisor = rsDivisor(ecc);
        byte[][] dataBlocks = new byte[blocks][], eccBlocks = new byte[blocks][];
        for (int i = 0; i < blocks; i++) {
            dataBlocks[i] = java.util.Arrays.copyOfRange(data, i * per, (i + 1) * per);
            eccBlocks[i] = rsRemainder(dataBlocks[i], divisor);
        }
        byte[] out = new byte[TOTAL[version]];
        int k = 0;
        for (int j = 0; j < per; j++) for (int i = 0; i < blocks; i++) out[k++] = dataBlocks[i][j];
        for (int j = 0; j < ecc; j++) for (int i = 0; i < blocks; i++) out[k++] = eccBlocks[i][j];
        return out;
    }

    private static byte[] rsDivisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                result[j] = (byte) gfMultiply(result[j] & 0xFF, root);
                if (j + 1 < degree) result[j] ^= result[j + 1];
            }
            root = gfMultiply(root, 0x02);
        }
        return result;
    }

    private static byte[] rsRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) result[i] ^= (byte) gfMultiply(divisor[i] & 0xFF, factor);
        }
        return result;
    }

    /** Multiplication in the field GF(2^8) of the QR standard (polynomial 0x11D). */
    private static int gfMultiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    // ---------------------------------------------------------------- drawing
    private static void set(boolean[][] m, boolean[][] f, int x, int y, boolean dark) {
        m[y][x] = dark;
        f[y][x] = true;
    }

    private static void drawFunctionPatterns(boolean[][] m, boolean[][] f, int version) {
        int size = m.length;
        for (int i = 0; i < size; i++) {                      // timing lines
            set(m, f, 6, i, i % 2 == 0);
            set(m, f, i, 6, i % 2 == 0);
        }
        finder(m, f, 3, 3);
        finder(m, f, size - 4, 3);
        finder(m, f, 3, size - 4);
        if (version >= 2) {                                   // one alignment square (versions 2 to 6)
            int a = ALIGN[version];
            for (int dy = -2; dy <= 2; dy++) {
                for (int dx = -2; dx <= 2; dx++) set(m, f, a + dx, a + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
            }
        }
        drawFormatBits(m, f, 0);                              // reserves the format areas (real bits drawn later)
    }

    /** A corner square with its white border. */
    private static void finder(boolean[][] m, boolean[][] f, int cx, int cy) {
        int size = m.length;
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int d = Math.max(Math.abs(dx), Math.abs(dy)), x = cx + dx, y = cy + dy;
                if (x >= 0 && x < size && y >= 0 && y < size) set(m, f, x, y, d != 2 && d != 4);
            }
        }
    }

    /** Level M (bits 00) and the mask, protected by a BCH code, drawn twice. */
    private static void drawFormatBits(boolean[][] m, boolean[][] f, int mask) {
        int size = m.length;
        int data = mask;                                      // (level M = 0b00) << 3 | mask
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(m, f, 8, i, bit(bits, i));
        set(m, f, 8, 7, bit(bits, 6));
        set(m, f, 8, 8, bit(bits, 7));
        set(m, f, 7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(m, f, 14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(m, f, size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(m, f, 8, size - 15 + i, bit(bits, i));
        set(m, f, 8, size - 8, true);                         // the module that is always dark
    }

    /** The codewords in the zig-zag of two-module columns, from the bottom right corner. */
    private static void drawCodewords(boolean[][] m, boolean[][] f, byte[] data) {
        int size = m.length, i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;                        // skip the vertical timing line
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!f[y][x] && i < data.length * 8) {
                        m[y][x] = bit(data[i >>> 3], 7 - (i & 7));
                        i++;
                    }
                }
            }
        }
    }

    private static void applyMask(boolean[][] m, boolean[][] f, int mask) {
        int size = m.length;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean invert = switch (mask) {
                    case 0 -> (x + y) % 2 == 0;
                    case 1 -> y % 2 == 0;
                    case 2 -> x % 3 == 0;
                    case 3 -> (x + y) % 3 == 0;
                    case 4 -> (x / 3 + y / 2) % 2 == 0;
                    case 5 -> x * y % 2 + x * y % 3 == 0;
                    case 6 -> (x * y % 2 + x * y % 3) % 2 == 0;
                    default -> ((x + y) % 2 + x * y % 3) % 2 == 0;
                };
                if (invert && !f[y][x]) m[y][x] = !m[y][x];
            }
        }
    }

    /** The standard's four penalties: long runs, 2×2 blocks, finder-like patterns, dark/light balance. */
    private static long penalty(boolean[][] m) {
        int size = m.length;
        long result = 0;
        for (int pass = 0; pass < 2; pass++) {               // rows, then columns
            for (int a = 0; a < size; a++) {
                int run = 1;
                for (int b = 1; b <= size; b++) {
                    boolean same = b < size && get(m, pass, a, b) == get(m, pass, a, b - 1);
                    if (same) run++;
                    else {
                        if (run >= 5) result += 3 + (run - 5);
                        run = 1;
                    }
                }
                for (int b = 0; b + 10 < size; b++) {          // 1:1:3:1:1 with four light modules on one side
                    boolean core = get(m, pass, a, b + 4) && !get(m, pass, a, b + 5) && get(m, pass, a, b + 6)
                            && get(m, pass, a, b + 7) && get(m, pass, a, b + 8) && !get(m, pass, a, b + 9) && get(m, pass, a, b + 10);
                    boolean before = !get(m, pass, a, b) && !get(m, pass, a, b + 1) && !get(m, pass, a, b + 2) && !get(m, pass, a, b + 3);
                    boolean coreLeft = get(m, pass, a, b) && !get(m, pass, a, b + 1) && get(m, pass, a, b + 2) && get(m, pass, a, b + 3)
                            && get(m, pass, a, b + 4) && !get(m, pass, a, b + 5) && get(m, pass, a, b + 6);
                    boolean after = !get(m, pass, a, b + 7) && !get(m, pass, a, b + 8) && !get(m, pass, a, b + 9) && !get(m, pass, a, b + 10);
                    if (core && before) result += 40;
                    if (coreLeft && after) result += 40;
                }
            }
        }
        int dark = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (m[y][x]) dark++;
                if (x + 1 < size && y + 1 < size && m[y][x] == m[y][x + 1] && m[y][x] == m[y + 1][x] && m[y][x] == m[y + 1][x + 1]) result += 3;
            }
        }
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        return result + Math.max(0, k) * 10L;
    }

    private static boolean get(boolean[][] m, int pass, int a, int b) { return pass == 0 ? m[a][b] : m[b][a]; }

    private static boolean bit(int x, int i) { return ((x >>> i) & 1) != 0; }

    /** Bits written one after the other, most significant first. */
    private static final class BitWriter {
        private final java.util.BitSet set = new java.util.BitSet();
        int length;

        void put(int value, int count) {
            for (int i = count - 1; i >= 0; i--) set.set(length++, ((value >>> i) & 1) != 0);
        }

        byte[] toBytes() {
            byte[] out = new byte[length / 8];
            for (int i = 0; i < length; i++) if (set.get(i)) out[i >>> 3] |= (byte) (0x80 >>> (i & 7));
            return out;
        }
    }
}
