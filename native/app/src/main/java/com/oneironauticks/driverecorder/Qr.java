package com.oneironauticks.driverecorder;

import java.util.Arrays;

/** One short address as a QR code. Fixed at version 4 (33 modules), error correction M: up to 62 bytes. */
final class Qr {
    static final int N = 33;
    private static final int DATA = 32, EC = 18, BLOCKS = 2, MAX = DATA * BLOCKS - 2;
    private static final int[] EXP = new int[510], LOG = new int[256];
    private static int[] gen = { 1 };
    static {
        for (int i = 0, x = 1; i < 255; i++) { EXP[i] = EXP[i + 255] = x; LOG[x] = i; x = x < 128 ? x * 2 : x * 2 ^ 0x11d; }
        for (int i = 0; i < EC; i++) { int[] g = Arrays.copyOf(gen, gen.length + 1); for (int k = gen.length; k > 0; k--) g[k] ^= mul(gen[k - 1], EXP[i]); gen = g; }
    }
    private Qr() { }
    private static int mul(int a, int b) { return a == 0 || b == 0 ? 0 : EXP[LOG[a] + LOG[b]]; }

    /** 33 x 33, true = black */
    static boolean[][] code(String ascii) {
        int len = ascii.length(); if (len > MAX) throw new IllegalArgumentException("too long for this QR code");
        int[] words = new int[DATA * BLOCKS]; words[0] = 4 << 4 | len >> 4; int carry = len & 15;
        for (int i = 0; i < len; i++) { int b = ascii.charAt(i) & 255; words[i + 1] = carry << 4 | b >> 4; carry = b & 15; }
        words[len + 1] = carry << 4; for (int i = len + 2, k = 0; i < words.length; i++, k++) words[i] = k % 2 == 0 ? 0xec : 0x11;
        int[][] fix = new int[BLOCKS][];
        for (int b = 0; b < BLOCKS; b++) { int[] r = Arrays.copyOf(Arrays.copyOfRange(words, b * DATA, (b + 1) * DATA), DATA + EC); for (int i = 0; i < DATA; i++) { int lead = r[i]; for (int k = 0; k < gen.length; k++) r[i + k] ^= mul(gen[k], lead); } fix[b] = Arrays.copyOfRange(r, DATA, DATA + EC); }
        int[] out = new int[(DATA + EC) * BLOCKS]; int n = 0;
        for (int i = 0; i < DATA; i++) for (int b = 0; b < BLOCKS; b++) out[n++] = words[b * DATA + i];
        for (int i = 0; i < EC; i++) for (int b = 0; b < BLOCKS; b++) out[n++] = fix[b][i];

        int[][] m = new int[N][N];                             // 0 = empty, 1 = white, 2 = black
        for (int[] at : new int[][] { { 3, 3 }, { 3, N - 4 }, { N - 4, 3 } }) square(m, at[0], at[1], 4);       // the three large squares in the corners
        square(m, N - 7, N - 7, 2);
        for (int i = 8; i < N - 8; i++) m[6][i] = m[i][6] = i % 2 == 0 ? 2 : 1;
        // format: error correction M (00), mask no. 0 (000) → with BCH added and the fixed value mixed in, it is always this
        for (int i = 0; i < 15; i++) { int bit = (0x5412 >> i & 1) + 1; m[i < 6 ? i : i < 8 ? i + 1 : N - 15 + i][8] = bit; m[8][i < 8 ? N - 1 - i : i == 8 ? 7 : 14 - i] = bit; }
        m[N - 8][8] = 2;
        boolean up = true; int k = 0;
        for (int right = N - 1; right > 0; right -= 2, up = !up) {
            if (right == 6) right = 5;
            for (int i = 0; i < N; i++) for (int x = right; x > right - 2; x--) {
                int y = up ? N - 1 - i : i; if (m[y][x] != 0) continue;
                boolean one = k < out.length * 8 && (out[k >> 3] >> 7 - (k & 7) & 1) == 1; k++;
                m[y][x] = one != ((y + x) % 2 == 0) ? 2 : 1;
            }
        }
        boolean[][] dark = new boolean[N][N]; for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) dark[y][x] = m[y][x] == 2;
        return dark;
    }
    private static void square(int[][] m, int cy, int cx, int r) {
        for (int y = -r; y <= r; y++) for (int x = -r; x <= r; x++) if (cy + y >= 0 && cy + y < N && cx + x >= 0 && cx + x < N) { int d = Math.max(Math.abs(y), Math.abs(x)); m[cy + y][cx + x] = (r == 4 ? d != 2 && d != 4 : d != 1) ? 2 : 1; }
    }
}
