package com.oneironauticks.driverecorder;

/** Thins a long route to what the screen needs. Does not depend on Android. */
public final class Thin {
    /**
     * Which of n points to keep (about max). One third is spread evenly (for the speed and altitude graphs); the rest are the points whose removal would change the shape of the route most.
     * Keeping every so many points instead would cut the bends of a long drive straight. lat, lon = degrees x 1,000,000
     */
    public static boolean[] keep(int[] lat, int[] lon, int n, int max) {
        boolean[] keep = new boolean[n];
        if (n <= max) { java.util.Arrays.fill(keep, true); return keep; }
        int even = max / 3, step = (n + even - 1) / even;
        double cos = Math.cos(Math.toRadians(lat[0] / 1e6));
        double[] far = new double[n];                      // how far the route moves without this point (Douglas-Peucker)
        int[] stack = new int[n * 2 + 2]; int top = 0;
        stack[top++] = 0; stack[top++] = n - 1; far[0] = far[n - 1] = 1e18;
        while (top > 0) {
            int b = stack[--top], a = stack[--top], at = -1; double most = -1, dx = (lon[b] - lon[a]) * cos, dy = lat[b] - lat[a], l = dx * dx + dy * dy;
            for (int i = a + 1; i < b; i++) {
                double x = (lon[i] - lon[a]) * cos, y = lat[i] - lat[a], t = l == 0 ? 0 : Math.max(0, Math.min(1, (x * dx + y * dy) / l)), d = Math.hypot(x - dx * t, y - dy * t);
                if (d > most) { most = d; at = i; }
            }
            if (at < 0) continue;
            far[at] = Math.min(most, Math.min(far[a], far[b]));       // cannot matter more than the point it was split from
            stack[top++] = a; stack[top++] = at; stack[top++] = at; stack[top++] = b;
        }
        double[] rank = far.clone(); java.util.Arrays.sort(rank);
        double least = rank[n - (max - even)];
        for (int i = 0; i < n; i++) keep[i] = i % step == 0 || far[i] >= least && far[i] > 0;
        return keep;
    }
}
