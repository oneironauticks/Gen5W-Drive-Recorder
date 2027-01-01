package com.oneironauticks.driverecorder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Follows the tunnel roads in the map. A car cannot leave the road in a tunnel, so the distance driven gives the position.
 * Does not depend on Android.
 *
 * Finds the tunnel that fits the place and direction of entry (enter), links up every way including branches (routes), and picks the one that best fits the car's directions so far (choose).
 * At the way out it picks again among the ways that lead to the exit (exit). If none fits it says so: better than snapping to the wrong road.
 */
public final class Road {
    static final int ZOOM = 14;                        // one map tile = about 2 km
    private static final double REACH = 700, TOUCH = 3, OPEN = 300, REST = 200, ANEW = 1000;      // m. Surroundings to read / gap that still counts as connected / how far to continue outside the tunnel / how far to look straight on at the end of a road / an entrance this far from the one before forgets what was read there
    private static final int MOST = 64;

    /** One road of the map. oneway: 1 = only in the direction written, -1 = only against it, 0 = both. */
    public static final class Line { public double[] lat, lon; public boolean tunnel; public int oneway; }
    public interface Source { List<Line> read(double lat, double lon, List<int[]> tiles); }

    /** A way in one direction only. Coordinates in m. */
    private static final class Piece {
        double[] x, y, s; boolean tunnel; double x0 = 1e18, y0 = 1e18, x1 = -1e18, y1 = -1e18;
        List<Hit> next, forks;
        double length() { return s[s.length - 1]; }
    }
    private static final class Hit { Piece p; double s, off, dir, turn; }        // the place at s m along p. off = distance up to there, dir = direction there (radians, north = 0, east is +)
    private static final class Route { double[] x, y, s; double off; double length() { return s[s.length - 2]; } }       // the last point is a straight extension of the end, so it is not part of the length

    private final Source source;
    private double lat0, lon0, cos;
    private final Set<Long> loaded = new HashSet<>();
    private final List<Piece> pieces = new ArrayList<>(), spare = new ArrayList<>();      // spare = ordinary roads far from a tunnel. Looked at again if the next tile has a tunnel
    private final List<Hit> starts = new ArrayList<>();
    private double upTo;
    private List<Route> routes = new ArrayList<>();
    private Route best;
    private boolean found;                             // best leads to the exit that was seen: it is not chosen again
    private final List<double[]> turns = new ArrayList<>();       // { distance since entry, direction of the car then }

    public Road(Source source) { this.source = source; }

    // ---- reading the map ----
    long slow;                                         // Longest time one read of the map took (ms). The recorder waits during it
    private boolean load(double lat, double lon) {
        long begin = System.nanoTime();
        int n = 1 << ZOOM;
        double dLat = REACH / 111195, dLon = dLat / Math.cos(Math.toRadians(lat));
        List<int[]> want = new ArrayList<>();
        for (int x = tileX(lon - dLon, n); x <= tileX(lon + dLon, n); x++) for (int y = tileY(lat + dLat, n); y <= tileY(lat - dLat, n); y++)
            if (loaded.add((long) x * n + y)) want.add(new int[] { x, y });
        if (want.isEmpty()) return false;
        int had = pieces.size(), left = spare.size();
        for (Line l : source.read(lat, lon, want)) {
            if (l.oneway >= 0) keep(piece(l, false));
            if (l.oneway <= 0) keep(piece(l, true));
        }
        // ordinary roads that continue from the end of a tunnel: needed between short tunnels and right after the exit. Those from before have been compared with the tunnels from before
        for (int i = spare.size() - 1; i >= 0; i--) if (nearTunnel(spare.get(i), i < left ? had : 0)) pieces.add(spare.remove(i));
        for (Piece p : pieces) p.next = p.forks = null;
        slow = Math.max(slow, (System.nanoTime() - begin) / 1000000);
        return true;
    }
    private static int tileX(double lon, int n) { return (int) ((lon + 180) / 360 * n); }
    private static int tileY(double lat, int n) { double r = Math.toRadians(lat); return (int) ((1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * n); }
    private void keep(Piece p) { if (p.length() >= 1) (p.tunnel ? pieces : spare).add(p); }
    private Piece piece(Line l, boolean back) {
        int n = l.lat.length;
        Piece p = new Piece(); p.x = new double[n]; p.y = new double[n]; p.tunnel = l.tunnel;
        for (int i = 0; i < n; i++) {
            int k = back ? n - 1 - i : i;
            p.x[i] = (l.lon[k] - lon0) * 111195 * cos; p.y[i] = (l.lat[k] - lat0) * 111195;
            p.x0 = Math.min(p.x0, p.x[i]); p.x1 = Math.max(p.x1, p.x[i]); p.y0 = Math.min(p.y0, p.y[i]); p.y1 = Math.max(p.y1, p.y[i]);
        }
        p.s = lengths(p.x, p.y);
        return p;
    }
    private static double[] lengths(double[] x, double[] y) { double[] s = new double[x.length]; for (int i = 1; i < s.length; i++) s[i] = s[i - 1] + Math.hypot(x[i] - x[i - 1], y[i] - y[i - 1]); return s; }
    private boolean nearTunnel(Piece p, int from) {
        for (int i = from; i < pieces.size(); i++) { Piece t = pieces.get(i); if (t.tunnel) for (int e = 0; e < 2; e++) { int k = e == 0 ? 0 : t.x.length - 1; if (project(p, t.x[k], t.y[k], OPEN, 0) != null) return true; } }
        return false;
    }

    // ---- linking roads ----
    /** The place on p closest to (x, y), only beyond from m. null if it is farther than reach. */
    private static Hit project(Piece p, double x, double y, double reach, double from) {
        if (x < p.x0 - reach || x > p.x1 + reach || y < p.y0 - reach || y > p.y1 + reach) return null;
        Hit h = nearest(p.x, p.y, p.s, x, y, from, 1e18);
        if (h == null || h.off > reach) return null;
        h.p = p;
        return h;
    }
    private static Hit nearest(double[] px, double[] py, double[] ps, double x, double y, double from, double to) {
        Hit h = null;
        for (int i = 1; i < px.length; i++) {
            double l = ps[i] - ps[i - 1];
            if (l <= 0 || ps[i] < from || ps[i - 1] > to) continue;
            double vx = (px[i] - px[i - 1]) / l, vy = (py[i] - py[i - 1]) / l, t = (x - px[i - 1]) * vx + (y - py[i - 1]) * vy;
            t = Math.max(Math.max(0, from - ps[i - 1]), Math.min(Math.min(l, to - ps[i - 1]), t));
            double off = Math.hypot(px[i - 1] + vx * t - x, py[i - 1] + vy * t - y);
            if (h == null || off < h.off) { h = new Hit(); h.off = off; h.s = ps[i - 1] + t; h.dir = Math.atan2(vx, vy); }
        }
        return h;
    }
    /** { x, y, direction }. Past the end it goes straight on in the last direction. */
    private static double[] point(double[] px, double[] py, double[] ps, double s) {
        int i = 1;
        while (i < ps.length - 1 && ps[i] < s) i++;
        while (i < ps.length - 1 && ps[i] == ps[i - 1]) i++;
        double l = Math.max(1e-6, ps[i] - ps[i - 1]), vx = (px[i] - px[i - 1]) / l, vy = (py[i] - py[i - 1]) / l;
        return new double[] { px[i - 1] + vx * (s - ps[i - 1]), py[i - 1] + vy * (s - ps[i - 1]), Math.atan2(vx, vy) };
    }
    /** { x, y, direction } on a curve through all points of the map. The map draws a bend as short straight lines, but its points are in the middle of the road.
     * The curve passes each point in the mean direction of the lines before and after it, and leaves the line by no more than 2 x BOW (1.5 m) for both sides together: less than half a lane. */
    private static double[] curve(Route r, double s) {
        int i = 1;
        while (i < r.s.length - 1 && r.s[i] < s) i++;
        double l = r.s[i] - r.s[i - 1], t = s - r.s[i - 1], dir = head(r, i);
        double[] a = bow(-lean(r, i - 1), l, t), b = bow(lean(r, i), l, l - t);
        double off = a[0] - b[0];
        return new double[] { r.x[i - 1] + Math.sin(dir) * t + Math.cos(dir) * off, r.y[i - 1] + Math.cos(dir) * t - Math.sin(dir) * off, dir + Math.atan(a[1] + b[1]) };
    }
    private static final double BOW = 0.75;            // m
    /** A curve that leaves with slope m and soon returns to the line: at t m along it, { distance from the line, slope } */
    private static double[] bow(double m, double l, double t) {
        double d = Math.min(l, BOW * 6.75 / Math.max(1e-9, Math.abs(m))), u = t / d;       // the maximum of u(1-u)² is 1/6.75
        return u < 0 || u >= 1 ? new double[2] : new double[] { m * d * u * (1 - u) * (1 - u), m * (1 - u) * (1 - 3 * u) };
    }
    private static double head(Route r, int i) { return Math.atan2(r.x[i] - r.x[i - 1], r.y[i] - r.y[i - 1]); }
    /** Slope of half the angle at point i. A turn of more than 90 degrees counts as 45. */
    private static double lean(Route r, int i) {
        if (i == 0 || i == r.x.length - 1) return 0;
        double turn = Math.IEEEremainder(head(r, i + 1) - head(r, i), 2 * Math.PI);
        return Math.tan(Math.max(-Math.PI / 4, Math.min(Math.PI / 4, turn / 2)));
    }
    private static double angle(double a, double b) { return Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI)); }

    /** Whether a from s on is the same road as b. At the edge of a map tile the same road appears twice. A gentle fork overlaps for the first tens of meters, so look where b ends (span m ahead). */
    private static boolean same(Piece a, double s, Piece b, double span) {
        double[] q = point(a.x, a.y, a.s, Math.min(a.length(), s + span));
        return project(b, q[0], q[1], TOUCH, 0) != null;
    }
    private void connect(Piece a) {
        if (a.next != null) return;
        a.next = new ArrayList<>(); a.forks = new ArrayList<>();
        int e = a.x.length - 1; double out = point(a.x, a.y, a.s, a.length())[2];
        for (Piece b : pieces) {
            if (b == a) continue;
            Hit h = project(b, a.x[e], a.y[e], TOUCH, 0);
            if (h != null && b.length() - h.s >= 5 && (h.turn = angle(point(b.x, b.y, b.s, h.s + 0.5)[2], out)) < Math.PI / 3) a.next.add(h);
            Hit f = project(a, b.x[0], b.y[0], TOUCH, 0);
            if (f != null && a.length() - f.s > 1 && angle(point(b.x, b.y, b.s, 0)[2], f.dir) < Math.PI / 3 && !same(b, 0, a, a.length() - f.s)) { Hit g = new Hit(); g.p = b; g.s = f.s; a.forks.add(g); }
        }
        Collections.sort(a.next, new Comparator<Hit>() { @Override public int compare(Hit p, Hit q) { return Double.compare(p.turn, q.turn); } });
        for (int i = 0; i < a.next.size(); i++) for (int k = a.next.size() - 1; k > i; k--) {
            Hit p = a.next.get(i), q = a.next.get(k);
            if (!same(q.p, q.s, p.p, p.p.length() - p.s) && !same(p.p, p.s, q.p, q.p.length() - q.s)) continue;
            if (q.p.length() - q.s > p.p.length() - p.s) a.next.set(i, q);
            a.next.remove(k);
        }
    }

    /** Every way that can be taken from the entry, up to length m. The straightest comes first. */
    private void build(double length) {
        routes = new ArrayList<>(); upTo = length;
        for (Hit h : starts) {
            List<double[]> p = new ArrayList<>(); double[] q = point(h.p.x, h.p.y, h.p.s, h.s); p.add(new double[] { q[0] - h.turn * Math.sin(h.dir), q[1] - h.turn * Math.cos(h.dir) });      // turn = distance left to the entrance
            walk(h.p, h.s, p, 0, 0, length, h.off, 0);
        }
    }
    private void walk(Piece a, double from, List<double[]> before, double done, double open, double length, double off, int depth) {
        if (routes.size() >= MOST) return;
        if (depth > 60) { emit(new ArrayList<>(before), off); return; }
        connect(a);
        List<double[]> p = new ArrayList<>(before);
        double[] q = point(a.x, a.y, a.s, from), z = p.get(p.size() - 1);
        double at = done + Math.hypot(q[0] - z[0], q[1] - z[1]), stop = Math.min(a.length(), from + length - at);
        if (!a.tunnel) stop = Math.min(stop, from + OPEN - open);
        p.add(q);
        for (int i = 0; i < a.s.length; i++) if (a.s[i] > from && a.s[i] < stop) p.add(new double[] { a.x[i], a.y[i] });
        if (stop > from) p.add(point(a.x, a.y, a.s, stop));
        double run = a.tunnel ? 0 : open + Math.max(0, stop - from);
        if (stop < a.length() - 0.01 || a.next.isEmpty()) emit(p, off);
        else for (Hit h : a.next) walk(h.p, h.s, p, at + stop - from, run, length, off, depth + 1);
        for (Hit f : a.forks) if (f.s > from + 1 && f.s < stop) {
            List<double[]> k = new ArrayList<>(before); k.add(q);
            for (int i = 0; i < a.s.length; i++) if (a.s[i] > from && a.s[i] < f.s) k.add(new double[] { a.x[i], a.y[i] });
            walk(f.p, 0, k, length(k), a.tunnel ? 0 : open + f.s - from, length, off, depth + 1);
        }
    }
    private static double length(List<double[]> p) { double s = 0; for (int i = 1; i < p.size(); i++) s += Math.hypot(p.get(i)[0] - p.get(i - 1)[0], p.get(i)[1] - p.get(i - 1)[1]); return s; }
    private void emit(List<double[]> p, double off) {
        if (routes.size() >= MOST) return;
        if (p.size() < 2 || length(p) <= 0) return;
        for (int i = p.size() - 1; i > 0; i--) if (Math.hypot(p.get(i)[0] - p.get(i - 1)[0], p.get(i)[1] - p.get(i - 1)[1]) < 0.05) p.remove(i);      // the same point appears twice where tiles are joined
        if (p.size() < 2) return;
        double[] e = p.get(p.size() - 1), z = null;
        for (int i = p.size() - 2; i >= 0 && z == null; i--) if (Math.hypot(e[0] - p.get(i)[0], e[1] - p.get(i)[1]) > 0.5) z = p.get(i);
        if (z == null) return;
        double l = Math.hypot(e[0] - z[0], e[1] - z[1]);
        p.add(new double[] { e[0] + (e[0] - z[0]) / l * REST, e[1] + (e[1] - z[1]) / l * REST });       // satellites come back a little after the end of the road
        Route r = new Route(); r.x = new double[p.size()]; r.y = new double[p.size()]; r.off = off;
        for (int i = 0; i < r.x.length; i++) { r.x[i] = p.get(i)[0]; r.y[i] = p.get(i)[1]; }
        r.s = lengths(r.x, r.y);
        routes.add(r);
    }

    /** By how many degrees on average this way differs from the car's directions so far. Only beyond from m. */
    private double misfit(Route r, double from) {
        double sum = 0; int n = 0;
        for (int i = turns.size() - 1; i >= 0 && turns.get(i)[0] >= from; i--) { sum += angle(point(r.x, r.y, r.s, turns.get(i)[0])[2], turns.get(i)[1]); n++; }
        return n == 0 ? 0 : Math.toDegrees(sum / n);
    }
    private void choose() {
        Route b = null; double least = 0;
        for (Route r : routes) { double c = r.off + 2 * misfit(r, 0); if (b == null || c < least) { b = r; least = c; } }
        if (b != null) best = b;             // if no new way was linked, keep the one in use
    }

    // ---- for the caller (Tunnel) ----
    /** Whether there is a tunnel here in this direction (degrees). Also finds it if GPS was lost a little before the entrance. */
    public boolean enter(double lat, double lon, double heading) {
        leave(); slow = 0;
        double dx = (lon - lon0) * 111195 * cos, dy = (lat - lat0) * 111195;
        if (loaded.isEmpty() || Math.hypot(dx, dy) > ANEW) {       // the recorder waits while this reads: with the roads of every tunnel since the start it took longer each time, up to 2 seconds
            loaded.clear(); pieces.clear(); spare.clear(); lat0 = lat; lon0 = lon; cos = Math.cos(Math.toRadians(lat)); dx = dy = 0;
        }
        load(lat, lon);
        double h = Math.toRadians(heading), lean = Math.toRadians(35);
        for (Piece p : pieces) {
            if (!p.tunnel) continue;
            Hit k = project(p, dx, dy, 150, 0);
            if (k == null) continue;
            double gx = p.x[0] - dx, gy = p.y[0] - dy, fore = gx * Math.sin(h) + gy * Math.cos(h);
            if (k.s == 0 && fore > 0) { k.off = Math.abs(gx * Math.cos(h) - gy * Math.sin(h)); k.turn = fore; }      // still in front of the entrance: only look at the sideways distance
            if (k.off <= 25 && angle(k.dir, h) <= lean) starts.add(k);
        }
        if (starts.isEmpty()) return false;
        build(3000); choose();
        return best != null;
    }

    /** The car has driven along m since entry and is heading heading degrees. */
    public void turned(double along, double heading) { if (turns.isEmpty() || along - turns.get(turns.size() - 1)[0] >= 10) { turns.add(new double[] { along, Math.toRadians(heading) }); if (routes.size() > 1) choose(); } }

    /** { latitude, longitude, direction } after driving along m since entry. */
    public double[] at(double along) {
        if (!found && best.length() - along < 600) {     // not much road left ahead: read more of the map
            double[] e = point(best.x, best.y, best.s, best.length());
            if (load(lat0 + e[1] / 111195, lon0 + e[0] / 111195 / cos) || best.length() > upTo - 1) { build(along + 3000); choose(); }
        }
        double[] q = curve(best, along);
        return new double[] { lat0 + q[1] / 111195, lon0 + q[0] / 111195 / cos, (Math.toDegrees(q[2]) + 360) % 360 };
    }

    /** The direction of the car is far from the chosen way: it is not this one. */
    public boolean wrong(double along) { return along > 200 && misfit(best, along - 200) > 30; }

    /** Picks the way that leads to the exit and returns its length (m). heading is NaN if unknown. NaN if no way fits. along = distance measured by speed. */
    double miss;                                       // Distance to the exit on the way chosen by exit (m)
    public double exit(double lat, double lon, double heading, double along) {
        load(lat, lon);
        build(along * 1.1 + 500);
        double x = (lon - lon0) * 111195 * cos, y = (lat - lat0) * 111195, least = 0, length = Double.NaN;
        for (Route r : routes) {
            Hit h = nearest(r.x, r.y, r.s, x, y, along * 0.9 - 60, along * 1.1 + 60);
            if (h == null || h.off > 25 || !Double.isNaN(heading) && angle(h.dir, Math.toRadians(heading)) > Math.PI / 6) continue;
            double c = h.off + r.off + 2 * misfit(r, 0) + Math.abs(h.s - along) * 0.05;
            if (Double.isNaN(length) || c < least) { least = c; length = h.s; miss = h.off; best = r; }
        }
        found = !Double.isNaN(length);
        return length;
    }

    public void leave() { starts.clear(); routes.clear(); turns.clear(); best = null; found = false; }
}
