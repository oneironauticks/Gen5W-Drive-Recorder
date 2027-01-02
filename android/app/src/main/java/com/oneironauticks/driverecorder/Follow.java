package com.oneironauticks.driverecorder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Finds the road the car is on, and puts the points of the drive on it, so that the line on the screen follows the road. Does not depend on Android. What was measured does not change.
 *
 * GPS is off by some meters, and so is the map. Where two roads run side by side, the nearest one is often the wrong one. So the way driven is judged as a whole (hidden Markov model):
 * every STEP meters, each road close by gets a cost for its distance and its direction, and for how well the way along the roads from the step before fits the distance driven. Being beside every road has a cost too. The chain of the lowest cost is the way.
 * What comes later can still change the chain, so a point gets its final place only when the car is lag steps further on.
 * On a parking lot, off the road, or on a road the map does not have, being beside every road costs least, and the points stay where they were measured.
 *
 * The values were found by simulation: drives on the roads of Korea with a GPS error of 4 to 8 m, in lanes, on parallel roads, and on places without a road.
 */
abstract class Follow {
    static final double STEP = 22;                     // m
    static final int NONE = Integer.MIN_VALUE;         // stays where it was measured
    private static final double REACH = 27, SIDE = 12.2, ALONG = 4.6;             // m: how far away a road is looked at / a place that is off by this much costs 1/2 / a distance driven that is off by this much costs 1
    private static final double SLOW = 2.6, AWAY = 11.2, CHANGE = 17.3;           // the cost of being beside every road, below 5 m/s and above 9 m/s / of leaving the road or coming onto one
    private static final double MOST_LEAN = 12, MOST_ALONG = 14, TURNED = 1.75;   // a direction can cost no more than this / a way that costs more is no way / radians: not this road
    private static final int CLOSE = 12, MANY = 20;    // roads that stay in the running at each step / more points than this for each step of lag only wait while the car stands

    /** One place the car can be at. d = piece and direction (Streets), s = m along it. BESIDE every road, or GONE: no longer in the net */
    private static final class Spot { int d = BESIDE; double s, x, y, cost; Spot from; }
    private static final int BESIDE = -1, GONE = -2;
    /** One place that was measured, with all places the car can be at */
    private static final class Step { double lat, lon, x, y, heading, speed, at; List<Spot> all = new ArrayList<>(); }
    /** A point that waits for its place. at = m driven until there */
    private static final class Wait { int[] p; double at; }

    private final int lag; private final double lean;            // steps / a direction that is off by this much costs 1/2 (radians)
    private Streets net; private Streets.Search look;
    private final List<Step> steps = new ArrayList<>();          // not final yet
    private final ArrayDeque<Wait> waits = new ArrayDeque<>();
    private Step last, here, pin; private Spot pinned;           // the newest step / where the car is now / the last final step and its place
    private double at;                                           // m driven
    private boolean ahead;                                       // here has been weighed

    /** With the direction from the car, a lean of 4.5 degrees is right. One worked out from the points of the drive is less exact */
    Follow(int lag, double lean) { this.lag = lag; this.lean = Math.toRadians(lean); }

    /** The final place of a point is known: p[5], p[6] = latitude and longitude x 1,000,000, or NONE. In the order in which they were added */
    abstract void placed(int[] p);

    Streets net() { return net; }
    /** The car has come close to the edge of the net: goes on in the next one */
    void net(Streets next) {
        List<Step> all = new ArrayList<>(steps);
        for (Step s : new Step[] { last, here, pin }) if (s != null && !all.contains(s)) all.add(s);
        Streets old = net; net = next; look = next.new Search(); from = to = null;
        for (Step s : all) {
            s.x = next.east(s.lon); s.y = next.north(s.lat);
            for (Spot c : s.all) {
                double heading = c.d < 0 ? 0 : old.heading(c.d);
                c.x = next.east(old.lon(c.x)); c.y = next.north(old.lat(c.y));
                if (c.d >= 0) find(c, heading);
            }
        }
        ahead = false;
    }
    /** The same piece in the next net. It may be cut in other places. Where two pieces meet, a place lies on both: it is the one with the same direction on which it is as far along as before */
    private void find(Spot c, double heading) {
        look.around(c.x, c.y, 1); c.d = GONE; double was = c.s, least = 1e9;
        for (int i = 0; i < look.n; i++) {
            int e = look.found[i]; double t = net.along(e, c.x, c.y);
            if (net.off(e, t, c.x, c.y) > .6) continue;
            for (int d = 2 * e; d <= 2 * e + 1; d++) {
                double by = Math.abs(turn(net.heading(d), heading)), s = (d & 1) == 0 ? t : net.len[e] - t, other = 1000 * by + Math.abs(s - was);
                if (net.allowed(d) && by < .05 && other < least) { least = other; c.d = d; c.s = s; }
            }
        }
    }
    private static double turn(double a, double b) { return Math.IEEEremainder(b - a, 2 * Math.PI); }

    /** Every position. heading = degrees, NaN if unknown. speed = m/s. moved = m driven since the one before */
    void move(double lat, double lon, double heading, double speed, double moved) {
        at += moved; ahead = false;
        if (net == null) return;
        if (last != null && at - last.at > 10 * STEP) { settle(); leave(); }                 // no positions for a while: starts again
        here = new Step(); here.lat = lat; here.lon = lon; here.x = net.east(lon); here.y = net.north(lat); here.heading = Math.toRadians(heading); here.speed = speed; here.at = at;
        if (last == null || at - last.at >= STEP) step();
    }
    private void step() {
        weighed(); last = here; steps.add(here);
        if (steps.size() > lag) fix(1);
    }
    /** A point of the drive at the present place: { seconds, latitude, longitude, altitude, speed, place }. It may still be moved until it is placed */
    void add(int[] p) {
        if (last == null) { p[5] = p[6] = NONE; placed(p); return; }
        Wait w = new Wait(); w.p = p; w.at = at; waits.add(w);
        if (waits.size() > MANY * lag) settle();
    }
    int waiting() { return waits.size(); }

    /** The car stands, or the drive ends: what is known now is final. The road stays in mind */
    void settle() {
        if (last == null) return;
        if (here != last && here.at > last.at) step();
        fix(steps.size());
        while (!waits.isEmpty()) place(waits.remove(), pin, pinned, pin, pinned);
    }
    /** Another drive, or another place. What still waits stays where it was measured */
    void leave() { steps.clear(); last = here = pin = null; pinned = null; from = to = null; ahead = false; while (!waits.isEmpty()) { int[] p = waits.remove().p; p[5] = p[6] = NONE; placed(p); } }

    // ---- where the car is now ----
    private void weighed() { if (!ahead) weigh(); }
    /** The place of the car on the road { latitude, longitude }. null if it is beside every road, or none is known */
    double[] now() {
        if (net == null || here == null) return null;
        weighed(); Spot b = best(here);
        return b.d == BESIDE ? null : new double[] { net.lat(b.y), net.lon(b.x) };
    }
    /** The points that still wait, as copies with the place that is most likely now in p[5] and p[6] */
    List<int[]> open() {
        List<int[]> all = new ArrayList<>(); if (waits.isEmpty()) return all;
        weighed(); boolean more = here != last; Step[] s = steps.toArray(new Step[steps.size() + (more ? 1 : 0)]); if (more) s[s.length - 1] = here;
        Spot[] way = back(best(here), s.length); int i = 0; Step a = pin; Spot was = pinned;
        for (Wait w : waits) {
            while (i < s.length - 1 && s[i].at < w.at) { a = s[i]; was = way[i++]; }
            Wait c = new Wait(); c.p = w.p.clone(); c.at = w.at;
            if (s.length == 0) set(c, pin, pinned, pin, pinned); else set(c, a, was, s[i], way[i]);
            all.add(c.p);
        }
        return all;
    }

    // ---- the places the car can be at, and what they cost ----
    private static Spot best(Step s) { Spot b = null; for (Spot c : s.all) if (b == null || c.cost < b.cost) b = c; return b; }
    /** The chain that leads to c, n places long */
    private static Spot[] back(Spot c, int n) { Spot[] all = new Spot[n]; for (int i = n - 1; i >= 0; i--) { all[i] = c; if (c.from != null) c = c.from; } return all; }

    private static final Comparator<Spot> CHEAP = new Comparator<Spot>() { @Override public int compare(Spot a, Spot b) { return Double.compare(a.cost, b.cost); } };
    /** Fills here.all */
    private void weigh() {
        ahead = true; Step s = here; if (s == last) return;
        s.all.clear(); look.around(s.x, s.y, REACH);
        for (int i = 0; i < look.n; i++) {
            int e = look.found[i]; double t = net.along(e, s.x, s.y), off = net.off(e, t, s.x, s.y);
            if (off > REACH) continue;
            for (int d = 2 * e; d <= 2 * e + 1; d++) {
                double by = Double.isNaN(s.heading) ? 0 : Math.abs(turn(net.heading(d), s.heading));
                if (!net.allowed(d) || by > TURNED) continue;
                Spot c = new Spot(); c.d = d; c.s = (d & 1) == 0 ? t : net.len[e] - t; c.x = net.x(d, c.s); c.y = net.y(d, c.s);
                c.cost = .5 * off * off / SIDE / SIDE + Math.min(MOST_LEAN, .5 * by * by / lean / lean); s.all.add(c);
            }
        }
        if (s.all.size() > CLOSE) { Collections.sort(s.all, CHEAP); s.all.subList(CLOSE, s.all.size()).clear(); }
        Spot beside = new Spot(); beside.x = s.x; beside.y = s.y; beside.cost = SLOW + (AWAY - SLOW) * Math.max(0, Math.min(1, (s.speed - 5) / 4)); s.all.add(beside);
        if (last == null) return;

        double moved = s.at - last.at, far = far(moved); int n = s.all.size(); double[] least = new double[n]; java.util.Arrays.fill(least, 1e9);
        for (Spot a : last.all) {
            if (a.d == GONE) continue;
            if (a.d >= 0) look.walk(a.d, a.s, far);
            for (int i = 0; i < n; i++) {
                Spot b = s.all.get(i); double c = a.d < 0 && b.d < 0 ? 0 : CHANGE;
                if (a.d >= 0 && b.d >= 0) { double way = way(a, b); if (way > far + net.len[b.d >> 1] || (c = Math.abs(way - moved) / ALONG) > MOST_ALONG) continue; }
                if (a.cost + c < least[i]) { least[i] = a.cost + c; b.from = a; }
            }
        }
        double min = 1e18;
        for (int i = n - 1; i >= 0; i--) { Spot b = s.all.get(i); if (b.from == null) { s.all.remove(i); continue; } b.cost += least[i]; min = Math.min(min, b.cost); }        // beside every road always remains
        for (Spot b : s.all) b.cost -= min;
    }
    private static double far(double moved) { return moved * 1.6 + 40; }
    /** m along the roads from a to b, right after look.walk from a. A little backward on the same piece is GPS */
    private double way(Spot a, Spot b) {
        double straight = a.d == b.d && b.s >= a.s - 4 ? Math.max(0, b.s - a.s) : 1e9;
        return Math.min(straight, look.far(net.from(b.d)) + b.s);
    }

    // ---- the final places ----
    /** The first n steps are final, and so are the points up to there */
    private void fix(int n) {
        if (n == 0) return;
        Spot[] way = back(best(last), steps.size());
        for (int i = 0; i < n; i++) {
            Step s = steps.get(i);
            while (!waits.isEmpty() && waits.peek().at <= s.at) place(waits.remove(), pin, pinned, s, way[i]);
            pin = s; pinned = way[i];
        }
        steps.subList(0, n).clear();
        for (Spot c : pin.all) c.from = null;                    // what is final is not looked at again
    }
    private void place(Wait w, Step a, Spot was, Step b, Spot is) { set(w, a, was, b, is); placed(w.p); }

    /** The place of a point between the steps a and b: at its share of the way along the roads, and if there is no such way, moved to the side by its share of what the two places were moved */
    private void set(Wait w, Step a, Spot was, Step b, Spot is) {
        int[] p = w.p; p[5] = p[6] = NONE;
        double share = a == null || b.at <= a.at ? 1 : Math.max(0, Math.min(1, (w.at - a.at) / (b.at - a.at))), px, py;
        if (is.d == BESIDE && (a == null || was.d == BESIDE || share == 1)) return;
        if (a != null && was.d >= 0 && is.d >= 0 && route(was, is, b.at - a.at)) {
            double s = share * routeLength; int i = 1; while (i < routes - 1 && routeAt[i] < s) i++;
            double l = routeAt[i] - routeAt[i - 1], u = l <= 0 ? 0 : (s - routeAt[i - 1]) / l;
            px = routeX[i - 1] + (routeX[i] - routeX[i - 1]) * u; py = routeY[i - 1] + (routeY[i] - routeY[i - 1]) * u;
        } else {
            px = net.east(p[2] / 1e6) + (is.x - b.x) * share + (share == 1 ? 0 : (was.x - a.x) * (1 - share)); py = net.north(p[1] / 1e6) + (is.y - b.y) * share + (share == 1 ? 0 : (was.y - a.y) * (1 - share));
        }
        p[5] = (int) Math.round(net.lat(py) * 1e6); p[6] = (int) Math.round(net.lon(px) * 1e6);
    }
    private Spot from, to; private boolean routed; private int routes; private double routeLength; private double[] routeX = new double[64], routeY = new double[64], routeAt = new double[64];
    /** The way along the roads from a to b: its corners, and m until each of them. false if there is none about as long as the car has driven */
    private boolean route(Spot a, Spot b, double moved) {
        if (a == from && b == to) return routed;                 // several points in a row are between the same two steps
        from = a; to = b; look.walk(a.d, a.s, far(moved)); double way = way(a, b);
        if (!(routed = way <= far(moved) + net.len[b.d >> 1] && Math.abs(way - moved) <= MOST_ALONG * ALONG)) return false;
        int n = 2, start = net.to(a.d);
        boolean corners = look.far(net.from(b.d)) + b.s <= way + 1e-6;       // else both are on the same piece
        if (corners) { n++; for (int node = net.from(b.d); node != start; node = net.from(look.by(node))) n++; }
        if (n > routeX.length) { routeX = new double[n * 2]; routeY = new double[n * 2]; routeAt = new double[n * 2]; }
        routes = n; routeX[0] = a.x; routeY[0] = a.y; routeX[n - 1] = b.x; routeY[n - 1] = b.y;
        if (corners) for (int node = net.from(b.d), i = n - 2; ; node = net.from(look.by(node)), i--) { routeX[i] = net.nodeX(node); routeY[i] = net.nodeY(node); if (node == start) break; }
        routeAt[0] = 0; for (int i = 1; i < n; i++) routeAt[i] = routeAt[i - 1] + Math.hypot(routeX[i] - routeX[i - 1], routeY[i] - routeY[i - 1]);
        routeLength = routeAt[n - 1];
        return true;
    }

    // ---- a finished drive ----
    /** The net around a place, read from the map */
    interface Source { Streets around(double lat, double lon); }
    private static final double NEAR = 300, APART = 10, LOST = 60;        // m: closer than this to its edge, the next net is needed / the direction at a point is that from the one APART before to the one APART after, unless they are further away than LOST

    /**
     * How far each point of a finished drive has to be moved to lie on its road (by). null if the map has no road anywhere near.
     * all = 5 numbers for each point (Store.POINT). Here the chain is known for a kilometer after each point.
     */
    static int[] whole(int[] all, Source roads) {
        final int[] by = new int[all.length / 5 * 2]; boolean found = false; double heading = Double.NaN;
        Follow f = new Follow(50, 8) { int k; @Override void placed(int[] p) { by(p, by, k++); } };
        for (int i = 0; i < all.length / 5; i++) {
            int[] p = { 0, all[5 * i + 1], all[5 * i + 2], 0, 0, 0, 0 }; double lat = p[1] / 1e6, lon = p[2] / 1e6, moved = i == 0 ? 0 : apart(all, i - 1, i);
            if (f.net == null || f.net.room(lat, lon) < NEAR) { f.net(roads.around(lat, lon)); found |= f.net.pieces > 0; }
            if (i == 0 || moved > 0) heading = heading(all, i);          // while the car stands, there may be hundreds of points at one place
            f.move(lat, lon, heading, all[5 * i + 4] / 100.0, moved); f.add(p);
        }
        f.settle();
        return found ? by : null;
    }
    /** Puts down at number k how far a point has to be moved to its final place: north, east, degrees x 1,000,000. 0, 0 = it is beside every road and shown where it was measured. One that was measured right on its road, like those in a tunnel, is moved by 0.1 m, to tell it from those */
    static void by(int[] p, int[] by, int k) { boolean on = p[5] != NONE; by[2 * k] = on ? p[5] - p[1] : 0; by[2 * k + 1] = on ? p[6] - p[2] : 0; if (on && (by[2 * k] | by[2 * k + 1]) == 0) by[2 * k] = 1; }
    private static double heading(int[] all, int i) {
        int a = i, b = i; while (a > 0 && apart(all, a, i) < APART) a--; while (b < all.length / 5 - 1 && apart(all, b, i) < APART) b++;
        if (apart(all, a, i) > LOST) a = i; if (apart(all, b, i) > LOST) b = i;
        double north = all[5 * b + 1] - all[5 * a + 1], east = (all[5 * b + 2] - all[5 * a + 2]) * Math.cos(Math.toRadians(all[5 * i + 1] / 1e6));
        return north == 0 && east == 0 ? Double.NaN : Math.toDegrees(Math.atan2(east, north));
    }
    private static double apart(int[] all, int i, int k) { return Math.hypot(all[5 * i + 1] - all[5 * k + 1], (all[5 * i + 2] - all[5 * k + 2]) * Math.cos(Math.toRadians(all[5 * i + 1] / 1e6))) * .111195; }
}
