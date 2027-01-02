package com.oneironauticks.driverecorder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The drivable roads around a place as a net of straight pieces, in meters from that place. Does not depend on Android.
 * Never changes once it is built: one thread can build the next one while another still uses this one.
 * Each piece has two directions: 2 x number from its end a to its end b, and 2 x number + 1 from b to a.
 */
final class Streets {
    static final int ZOOM = 14;                        // one map tile = about 2 km
    private static final double DEGREE = 111195, CELL = 40, MARGIN = 300;        // m

    /** The roads of one map tile as they were read: the points of all roads one after the other (degrees x 1,000,000), and for each road where it ends and its direction. 1 = only in the direction written, -1 = only against it, 0 = both */
    static final class Part {
        final int x, y; int points, roads;
        int[] lat = new int[1024], lon = new int[1024], end = new int[64]; byte[] one = new byte[64];
        Part(int x, int y) { this.x = x; this.y = y; }
        void point(double la, double lo) {
            if (points == lat.length) { lat = Arrays.copyOf(lat, points * 2); lon = Arrays.copyOf(lon, points * 2); }
            lat[points] = (int) Math.round(la * 1e6); lon[points++] = (int) Math.round(lo * 1e6);
        }
        /** The points added since the last call are one road */
        void road(int oneway) {
            if (roads == end.length) { end = Arrays.copyOf(end, roads * 2); one = Arrays.copyOf(one, roads * 2); }
            end[roads] = points; one[roads++] = (byte) oneway;
        }
    }

    /** Numbers keys in the order in which they first appear */
    private static final class Numbers {
        private final long[] key; private final int[] number; int n;
        Numbers(int most) { int size = Integer.highestOneBit(Math.max(8, most)) * 4; key = new long[size]; number = new int[size]; }
        int of(long k) {
            int mask = key.length - 1, i = (int) (k * 0x9E3779B97F4A7C15L >>> 32) & mask;
            for (; number[i] != 0; i = i + 1 & mask) if (key[i] == k) return number[i] - 1;
            key[i] = k; number[i] = ++n;
            return n - 1;
        }
    }

    private final double lat0, lon0, cos, west, south, east, north;      // the last four: the map tiles this was built from
    private double[] x, y; private int nodes;
    private int[] a, b; private byte[] one; double[] len; int pieces;
    private double left, low; private int cols, rows; private int[] cellAt, cell;        // which pieces run through each square of CELL m
    private int[] outAt, out;                          // the directions that lead away from each node

    /** lat, lon = the place in the middle, degrees */
    Streets(List<Part> parts, double lat, double lon) {
        lat0 = lat; lon0 = lon; cos = Math.cos(Math.toRadians(lat));
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = -1, y1 = -1, most = 0;
        for (Part p : parts) { x0 = Math.min(x0, p.x); x1 = Math.max(x1, p.x); y0 = Math.min(y0, p.y); y1 = Math.max(y1, p.y); most += p.points; }
        west = east(lonOf(x0)); east = east(lonOf(x1 + 1)); north = north(latOf(y0)); south = north(latOf(y1 + 1));
        x = new double[most]; y = new double[most]; a = new int[most]; b = new int[most]; one = new byte[most];
        Numbers at = new Numbers(most), have = new Numbers(most);
        for (Part p : parts) for (int r = 0, i = 0; r < p.roads; r++) for (int before = -1, n; i < p.end[r]; i++, before = n) {
            n = at.of((long) p.lat[i] << 32 | p.lon[i] & 0xffffffffL);
            if (n == nodes) { x[n] = east(p.lon[i] / 1e6); y[n] = north(p.lat[i] / 1e6); nodes++; }
            if (before >= 0 && !outside(before, n)) piece(before, n, p.one[r], have);
        }
        grid(); tie(); link();
    }
    /** Around the edge of a tile, and where the maps of two countries overlap, the same piece comes twice */
    private void piece(int from, int to, byte oneway, Numbers have) {
        if (from == to || have.of((long) Math.min(from, to) << 32 | Math.max(from, to)) < pieces) return;
        a[pieces] = from; b[pieces] = to; one[pieces++] = oneway;
    }
    private boolean outside(int p, int q) { return Math.max(x[p], x[q]) < west - MARGIN || Math.min(x[p], x[q]) > east + MARGIN || Math.max(y[p], y[q]) < south - MARGIN || Math.min(y[p], y[q]) > north + MARGIN; }

    private void grid() {
        len = new double[pieces]; double right = left = 0, top = low = 0;
        for (int e = 0; e < pieces; e++) {
            len[e] = Math.hypot(x[b[e]] - x[a[e]], y[b[e]] - y[a[e]]);
            left = Math.min(left, Math.min(x[a[e]], x[b[e]])); right = Math.max(right, Math.max(x[a[e]], x[b[e]])); low = Math.min(low, Math.min(y[a[e]], y[b[e]])); top = Math.max(top, Math.max(y[a[e]], y[b[e]]));
        }
        cols = (int) ((right - left) / CELL) + 1; rows = (int) ((top - low) / CELL) + 1; cellAt = new int[cols * rows + 1]; cell = null;
        for (int pass = 0; pass < 2; pass++) {
            for (int e = 0; e < pieces; e++) {
                double ax = x[a[e]] - left, bx = x[b[e]] - left, ay = y[a[e]] - low, by = y[b[e]] - low;
                for (int c = (int) (Math.min(ax, bx) / CELL); c <= (int) (Math.max(ax, bx) / CELL); c++) for (int r = (int) (Math.min(ay, by) / CELL); r <= (int) (Math.max(ay, by) / CELL); r++) {
                    double mx = left + (c + .5) * CELL, my = low + (r + .5) * CELL;
                    if (off(e, along(e, mx, my), mx, my) > CELL * .75) continue;
                    if (cell == null) cellAt[r * cols + c + 1]++; else cell[cellAt[r * cols + c]++] = e;
                }
            }
            if (cell == null) { for (int i = 1; i < cellAt.length; i++) cellAt[i] += cellAt[i - 1]; cell = new int[cellAt[cellAt.length - 1]]; }
            else { System.arraycopy(cellAt, 0, cellAt, 1, cellAt.length - 1); cellAt[0] = 0; }
        }
    }
    /** A road that ends on another one without a point in common is tied to it. The roads are cut at the edge of a tile, so there it is the rule */
    private void tie() {
        int[] ends = new int[nodes]; for (int e = 0; e < pieces; e++) { ends[a[e]]++; ends[b[e]]++; }
        List<double[]> cuts = new ArrayList<>(); Search s = new Search();        // { piece, m along it, node }
        for (int n = 0; n < nodes; n++) {
            if (ends[n] != 1) continue;
            s.around(x[n], y[n], 1);
            for (int i = 0; i < s.n; i++) { int e = s.found[i]; double t = along(e, x[n], y[n]); if (a[e] != n && b[e] != n && t > .3 && t < len[e] - .3 && off(e, t, x[n], y[n]) < .6) cuts.add(new double[] { e, t, n }); }
        }
        if (cuts.isEmpty()) return;
        Collections.sort(cuts, new Comparator<double[]>() { @Override public int compare(double[] p, double[] q) { return p[0] != q[0] ? Double.compare(p[0], q[0]) : Double.compare(p[1], q[1]); } });
        int[] oa = a, ob = b; byte[] was = one; int old = pieces, most = old + cuts.size(); a = new int[most]; b = new int[most]; one = new byte[most]; pieces = 0; Numbers have = new Numbers(most);
        for (int e = 0, c = 0; e < old; e++) { int from = oa[e]; for (; c < cuts.size() && cuts.get(c)[0] == e; c++) { int to = (int) cuts.get(c)[2]; piece(from, to, was[e], have); from = to; } piece(from, ob[e], was[e], have); }
        grid();
    }
    private void link() {
        outAt = new int[nodes + 1];
        for (int e = 0; e < pieces; e++) { if (one[e] >= 0) outAt[a[e] + 1]++; if (one[e] <= 0) outAt[b[e] + 1]++; }
        for (int i = 1; i <= nodes; i++) outAt[i] += outAt[i - 1];
        out = new int[outAt[nodes]]; int[] at = outAt.clone();
        for (int e = 0; e < pieces; e++) { if (one[e] >= 0) out[at[a[e]]++] = 2 * e; if (one[e] <= 0) out[at[b[e]]++] = 2 * e + 1; }
    }

    static int tileX(double lon) { return (int) ((lon + 180) / 360 * (1 << ZOOM)); }
    static int tileY(double lat) { double r = Math.toRadians(lat); return (int) ((1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << ZOOM)); }
    private static double lonOf(int tile) { return tile * 360.0 / (1 << ZOOM) - 180; }
    private static double latOf(int tile) { return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2.0 * tile / (1 << ZOOM))))); }

    double east(double lon) { return (lon - lon0) * DEGREE * cos; }
    double north(double lat) { return (lat - lat0) * DEGREE; }
    double lon(double east) { return lon0 + east / DEGREE / cos; }
    double lat(double north) { return lat0 + north / DEGREE; }
    /** How far a place is from the edge of what was read (m). Negative if it is outside */
    double room(double lat, double lon) { double px = east(lon), py = north(lat); return Math.min(Math.min(px - west, east - px), Math.min(py - south, north - py)); }

    /** The place on piece e closest to px, py: m from its end a */
    double along(int e, double px, double py) { double ax = x[a[e]], ay = y[a[e]], l = len[e]; return Math.max(0, Math.min(l, ((px - ax) * (x[b[e]] - ax) + (py - ay) * (y[b[e]] - ay)) / l)); }
    /** How far px, py is from the place t m along piece e */
    double off(int e, double t, double px, double py) { return Math.hypot(x(2 * e, t) - px, y(2 * e, t) - py); }
    int from(int d) { return (d & 1) == 0 ? a[d >> 1] : b[d >> 1]; }
    int to(int d) { return (d & 1) == 0 ? b[d >> 1] : a[d >> 1]; }
    /** The place s m along in direction d */
    double x(int d, double s) { double p = x[from(d)]; return p + (x[to(d)] - p) * s / len[d >> 1]; }
    double y(int d, double s) { double p = y[from(d)]; return p + (y[to(d)] - p) * s / len[d >> 1]; }
    double nodeX(int n) { return x[n]; }
    double nodeY(int n) { return y[n]; }
    /** Radians, north = 0, east is + */
    double heading(int d) { return Math.atan2(x[to(d)] - x[from(d)], y[to(d)] - y[from(d)]); }
    boolean allowed(int d) { return (d & 1) == 0 ? one[d >> 1] >= 0 : one[d >> 1] <= 0; }

    /** What one who looks around in the net has to remember while doing so. Not for two threads at once */
    final class Search {
        int[] found = new int[64]; int n;
        private final int[] seen = new int[pieces], been = new int[nodes], by = new int[nodes]; private final double[] far = new double[nodes]; private int looks, walks;
        private int[] open = new int[64], through = new int[64]; private double[] cost = new double[64];

        /** All pieces that may be within r m of px, py, into found */
        void around(double px, double py, double r) {
            n = 0; looks++;
            for (int i = Math.max(0, (int) ((py - r - low) / CELL)); i <= (py + r - low) / CELL && i < rows; i++) for (int k = Math.max(0, (int) ((px - r - left) / CELL)); k <= (px + r - left) / CELL && k < cols; k++)
                for (int c = cellAt[i * cols + k]; c < cellAt[i * cols + k + 1]; c++) {
                    int e = cell[c]; if (seen[e] == looks) continue;
                    seen[e] = looks; if (n == found.length) found = Arrays.copyOf(found, n * 2); found[n++] = e;
                }
        }

        /** Finds the shortest way along the roads from the place s m along in direction d to every node up to most m away (Dijkstra). A few dozen nodes, so the next one is simply looked for */
        void walk(int d, double s, double most) {
            walks++; int k = 0;
            open[k] = to(d); through[k] = d; cost[k++] = len[d >> 1] - s;
            while (k > 0) {
                int i = 0; for (int j = 1; j < k; j++) if (cost[j] < cost[i]) i = j;
                int node = open[i], came = through[i]; double c = cost[i];
                k--; open[i] = open[k]; through[i] = through[k]; cost[i] = cost[k];
                if (c > most) return;
                if (been[node] == walks) continue;
                been[node] = walks; by[node] = came; far[node] = c;
                for (int j = outAt[node]; j < outAt[node + 1]; j++) {
                    int next = out[j]; if (next >> 1 == came >> 1 || been[to(next)] == walks) continue;          // no turning around in the middle of the road
                    if (k == open.length) { open = Arrays.copyOf(open, k * 2); through = Arrays.copyOf(through, k * 2); cost = Arrays.copyOf(cost, k * 2); }
                    open[k] = to(next); through[k] = next; cost[k++] = c + len[next >> 1];
                }
            }
        }
        /** m to this node in the last walk. Very far if it was not reached */
        double far(int node) { return been[node] == walks ? far[node] : 1e9; }
        /** The direction by which the last walk came to this node */
        int by(int node) { return by[node]; }
    }
}
