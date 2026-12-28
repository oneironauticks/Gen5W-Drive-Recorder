package com.oneironauticks.driverecorder;

import java.util.ArrayList;
import java.util.List;

/**
 * Continues the route while satellites are lost, corrects it when they are back, and learns from the error. Does not depend on Android.
 *
 * Continuing: if positions worked out by the car keep coming they are used (follow), otherwise it moves on in the current direction by cluster speed x factor (step).
 * If the tunnel is in the map, only the distance is used and the place is found on the tunnel road (Road).
 * Correcting: if the tunnel road leads to the exit, the points are fitted to its length; otherwise they are bent to match the place and direction of the exit (join).
 * Learning: 1) Under good satellites, GPS speed / cluster speed is averaged per speed band. How much too high the cluster reads depends on the speed.
 * 2) At each tunnel exit, part of the forward error is added to trim. This reduces errors that do not show under good satellites.
 */
public final class Tunnel {
    private static final int BANDS = 8, WIDE = 20, ENOUGH = 20;       // number of speed bands, width in km/h, and how much has to be learned before the overall mean is no longer used
    private final double[] ratio = new double[BANDS + 1];               // the last slot is the overall mean
    private final int[] n = new int[BANDS + 1];
    public double trim = 1;
    public boolean news;                     // learned enough to be worth saving
    public String report;                    // Result of the last tunnel. No coordinates
    public double gain;                      // Real length of the tunnel road - distance measured by speed (m). Added to the distance of the drive
    Road road;                               // the tunnel road of the map. null if there is none

    private double heading = Double.NaN, bearing = Double.NaN, travelled, blind, since;       // blind = distance driven without news of the direction
    private TripMeter.Fix at, start, steady, seen;       // at = where we think the car is, start = where satellites were lost, seen = the last new position from the car
    private double steadyCar;
    private boolean open, lostWay;
    private int cars;                        // number of positions worked out by the car
    private boolean onRoad;                  // found the tunnel road and moving along it
    private double[] side = new double[2];   // how far to the side of the road the GPS place was when we moved onto it { latitude, longitude }
    private double entered, tried;           // where we moved onto the road / where we last looked (distance since satellites were lost)
    private final List<double[]> raw = new ArrayList<>();       // pairs with held: { latitude, longitude } before it was put on the road
    private final List<int[]> held = new ArrayList<>();
    private final List<Double> along = new ArrayList<>();       // distance driven up to each point of held

    public Tunnel() { java.util.Arrays.fill(ratio, 1); }

    /** Whether we are continuing without satellites. */
    public boolean open() { return open; }
    /** The points not corrected yet. */
    List<int[]> held() { return held; }

    /** Real speed in m/s when the cluster shows car km/h. */
    public double real(double car) { int b = band(car); return car / 3.6 * ratio[n[b] >= ENOUGH ? b : BANDS]; }
    private static int band(double car) { return Math.min(BANDS - 1, (int) (car / WIDE)); }

    /** A position under satellites came in. car = cluster speed at the same time, km/h (NaN if unknown). */
    public void real(TripMeter.Fix f, double car) {
        double gps = f.speed * 3.6;
        if (steady != null && f.t > steady.t && f.t - steady.t < 0.9) { if (!open) { if (f.speed > 2) turn(f); at = f; } return; }       // even at 5 per second, learn only once per 1 second
        boolean good = car >= 15 && f.accuracy <= 20 && f.alt != 0 && !Double.isNaN(f.alt);
        if (good && steady != null && f.t - steady.t <= 1.5 && Math.abs(gps - steady.speed * 3.6) <= 1.5 && Math.abs(car - steadyCar) <= 1.5 && gps / car >= 0.85 && gps / car <= 1.05) {
            learn(band(car), gps / car); if (car >= 30) learn(BANDS, gps / car);          // the slower, the more the cluster reads too high: keep it out of the overall mean
            if ((n[BANDS] + n[band(car)]) % 30 == 0) news = true;
        }
        steady = good ? f : null; steadyCar = car;
        if (open) return;                    // join changes it after comparing with the direction ahead
        if (f.speed > 2) turn(f);
        at = f;
    }
    /** Fast at first, then little by little (mean). Never below 2%, so that it follows a change of tires or season. */
    private void learn(int b, double r) { n[b] = Math.min(n[b] + 1, 1000000); ratio[b] += (r - ratio[b]) * Math.max(0.02, 1.0 / n[b]); }

    public String save() { StringBuilder s = new StringBuilder().append(trim); for (int i = 0; i <= BANDS; i++) s.append(' ').append(ratio[i]).append(' ').append(n[i]); return s.toString(); }
    /** If what was saved looks odd, learn from the start. */
    public void load(String s) {
        String[] a = s.split(" ");
        if (a.length != 2 * BANDS + 3) return;
        try {
            double[] r = new double[a.length];
            for (int i = 0; i < a.length; i++) { r[i] = Double.parseDouble(a[i]); if (i % 2 == 1 || i == 0) if (!(r[i] >= 0.85 && r[i] <= 1.05)) return; }
            trim = r[0];
            for (int i = 0; i <= BANDS; i++) { ratio[i] = r[2 * i + 1]; n[i] = (int) r[2 * i + 2]; }
        } catch (NumberFormatException e) { /* from the start */ }
    }

    /** Whether the position moved as much as the cluster speed says. Called for each position received. Waits while the same position repeats. */
    public boolean moves(TripMeter.Fix f, double car) {
        TripMeter.Fix a = seen;
        double dt = a == null ? 9 : f.t - a.t, d = a == null ? 0 : TripMeter.metres(a, f), want = car / 3.6 * dt;
        if (d < 0.5 && dt <= 2.5) return false;
        seen = copy(f);                      // follow moves f onto the road
        return car > 10 && dt > 0 && dt <= 2.5 && d > want * 0.5 && d < want * 1.5;
    }

    /** The position is unusable but the direction may be alive. If there were no satellites from the start (turned on underground), it starts from the place the car remembered. */
    public void turn(TripMeter.Fix f) {
        if (at == null && f.accuracy <= 60) at = f;
        if (Double.isNaN(f.bearing) || f.bearing == 0) return;
        boolean fresh = f.bearing != bearing;
        if (fresh) blind = 0;
        heading = bearing = f.bearing;
        if (fresh && onRoad) road.turned(travelled - entered, heading);
    }

    /** No satellites, but a position worked out by the car came in. */
    public void follow(TripMeter.Fix f) {
        if (at == null) at = f;
        begin();
        double dt = f.t - at.t;
        travelled += dt >= 0 && dt <= 5 ? (f.speed + at.speed) / 2 * dt : TripMeter.metres(at, f); cars++;       // same math as the distance of the drive (TripMeter)
        if (f.speed > 2) turn(f);
        blind = 0; at = copy(f);
        double[] q = place();
        if (q != null) { f.lat = q[0]; f.lon = q[1]; }
    }

    private static TripMeter.Fix copy(TripMeter.Fix f) {
        TripMeter.Fix c = new TripMeter.Fix();
        c.t = f.t; c.lat = f.lat; c.lon = f.lon; c.alt = f.alt; c.speed = f.speed; c.shown = f.shown; c.bearing = f.bearing; c.accuracy = f.accuracy; c.dark = f.dark; c.guess = f.guess;
        return c;
    }

    /** The place now on the tunnel road of the map { latitude, longitude, direction }. null if no road fits. Up to 300 m after the loss it looks again every 20 m. */
    private double[] place() {
        if (road == null) return null;
        if (!onRoad && !Double.isNaN(heading) && travelled <= 300 && travelled - tried >= 20) { tried = travelled; entered = travelled; onRoad = road.enter(at.lat, at.lon, heading); if (onRoad) side = gap(at, road.at(0)); }
        if (onRoad && road.wrong(travelled - entered)) { onRoad = false; tried = 1e9; }
        return onRoad ? on(travelled - entered) : null;
    }
    private static double[] gap(TripMeter.Fix f, double[] q) { return new double[] { f.lat - q[0], f.lon - q[1] }; }
    /** The place on the road. The GPS place and the road are a few meters apart sideways, so right after entry it moves over to the road at a slant. */
    private double[] on(double s) { return ease(road.at(s), side, s); }
    /** Shifts the place q, s m from the end, by the error. The shift fades to 0 smoothly within ten times the error, 60 m at most. */
    private static double[] ease(double[] q, double[] gap, double s) {
        double wide = Math.hypot(gap[0], gap[1] * Math.cos(Math.toRadians(q[0]))) * 111195, u = 1 - Math.max(0, s) / Math.max(1, Math.min(60, 10 * wide)), w = u <= 0 ? 0 : u * u * (3 - 2 * u);
        return new double[] { q[0] + gap[0] * w, q[1] + gap[1] * w, q[2] };
    }

    /** Where the car should be at time t (seconds) when the cluster shows car km/h. null if the start or the speed is unknown. */
    public TripMeter.Fix step(double t, double car) {
        if (at == null || Double.isNaN(car) || Double.isNaN(heading) || t <= at.t) return null;
        begin();
        TripMeter.Fix f = new TripMeter.Fix();
        f.t = t; f.guess = f.dark = true; f.shown = car / 3.6; f.speed = real(car) * trim; f.bearing = heading; f.accuracy = 10;
        double dt = t - at.t, d = dt > 5 ? 0 : (f.speed + at.speed) / 2 * dt, b = Math.toRadians(heading);       // a gap of more than 5 seconds (it stood in P): again from that place
        f.lat = at.lat + d * Math.cos(b) / 111195; f.lon = at.lon + d * Math.sin(b) / 111195 / Math.cos(Math.toRadians(at.lat));
        travelled += d;
        if ((blind += d) > 200) lostWay = true;
        at = f;
        double[] q = place();
        if (q == null) return f;
        TripMeter.Fix on = copy(f);
        on.lat = q[0]; on.lon = q[1]; on.bearing = q[2];
        return on;
    }
    private void begin() { if (!open) { open = true; start = at; since = at.t; tried = -1e9; } }

    /** Holds a continued point. p = { seconds, latitude x1e6, longitude x1e6, ... } */
    public void hold(int[] p) { held.add(p); along.add(travelled); raw.add(new double[] { at.lat, at.lon }); }

    /**
     * Satellites are back. Corrects and returns the points in between, and learns from the error. late = how many seconds before f.t the position of f was from.
     * If the direction is off, it is taken as having turned little by little with the distance and is turned back (exact on an evenly curved road). What remains is spread in proportion to the distance.
     */
    public List<int[]> join(TripMeter.Fix f, double late) {
        double ahead = Math.max(-2, Math.min(5, f.t - late - at.t)) * (f.speed + at.speed) / 2, all = travelled + ahead, h = Math.toRadians(heading);
        double length = onRoad ? road.exit(f.lat, f.lon, f.speed > 2 ? f.bearing : Double.NaN, all - entered) : Double.NaN;
        // GPS may have been lost on a mountain road above the tunnel: if the exit is away from the tunnel in the map and the place reached by direction is closer, it was not the tunnel
        if (!Double.isNaN(length) && road.miss > 10 && Math.hypot((at.lat - f.lat) * 111195 + ahead * Math.cos(h), (at.lon - f.lon) * 111195 * Math.cos(Math.toRadians(f.lat)) + ahead * Math.sin(h)) < road.miss) length = Double.NaN;
        if (!Double.isNaN(length)) return joinRoad(f, all, length);
        double cos = Math.cos(Math.toRadians(start.lat)), off = f.speed > 2 && !Double.isNaN(f.bearing) ? ((f.bearing - heading + 540) % 360) - 180 : 0;
        int k = held.size();
        double[] x = new double[k + 2], y = new double[k + 2], s = new double[k + 2];        // start, held points, end. m
        for (int i = 0; i < k; i++) { x[i + 1] = (raw.get(i)[1] - start.lon) * 111195 * cos; y[i + 1] = (raw.get(i)[0] - start.lat) * 111195; s[i + 1] = along.get(i); }
        x[k + 1] = (at.lon - start.lon) * 111195 * cos + ahead * Math.sin(h); y[k + 1] = (at.lat - start.lat) * 111195 + ahead * Math.cos(h); s[k + 1] = all;
        double ex = (f.lon - start.lon) * 111195 * cos, ey = (f.lat - start.lat) * 111195;
        double[] u = new double[k + 2], v = new double[k + 2];
        for (int i = 1; i < k + 2; i++) {
            double r = all > 0 ? Math.toRadians(off) * (s[i] + s[i - 1]) / 2 / all : 0, dx = x[i] - x[i - 1], dy = y[i] - y[i - 1];
            u[i] = u[i - 1] + dx * Math.cos(r) + dy * Math.sin(r); v[i] = v[i - 1] + dy * Math.cos(r) - dx * Math.sin(r);
        }
        double miss = Math.hypot(ex - x[k + 1], ey - y[k + 1]);
        if (Math.hypot(ex - u[k + 1], ey - v[k + 1]) < miss) { x = u; y = v; }                 // only if turning brings it closer
        double rx = ex - x[k + 1], ry = ey - y[k + 1], far = Math.hypot(x[k + 1], y[k + 1]);
        double fore = far > 0 ? (rx * x[k + 1] + ry * y[k + 1]) / far : 0, aside = far > 0 ? (rx * y[k + 1] - ry * x[k + 1]) / far : 0;

        List<int[]> out = new ArrayList<>();
        if (miss <= 2 * all + 100)                                                             // dropped if the error is impossible
            for (int i = 0; i < k; i++) {
                if (s[i + 1] > all) break;                                                     // points past the exit: if kept, the line would go back and forth
                int[] p = held.get(i); double w = all > 0 ? s[i + 1] / all : 0;
                p[1] = (int) Math.round((start.lat + (y[i + 1] + ry * w) / 111195) * 1e6); p[2] = (int) Math.round((start.lon + (x[i + 1] + rx * w) / 111195 / cos) * 1e6);
                out.add(p);
            }
        // Learns only from a long tunnel continued by speed, with the right direction. The first position may be off by about 10 m too, so the shorter the tunnel, the less it counts
        double wrong = far > 0 ? fore / far : 0;
        // a route without a known direction looks short by as much as it bends, so its forward error is not trusted
        boolean sure = cars == 0 && !lostWay && Math.abs(off) < 15, learns = sure && all >= 500 && Math.abs(aside) < 0.05 * all && Math.abs(wrong) < 0.1;
        if (learns) learnTrim(wrong, all);
        if (sure && far > all / 2 && Math.abs(aside) < 0.05 * all + 10 && Math.abs(wrong) < 0.2) gain = wrong * all;       // Corrects the distance as well. On a road that turns back, forward and backward cannot be told apart, so it is left alone
        if (all >= 50) report = String.format(java.util.Locale.US, "%.0f m, %.0f s, road none, car positions %d, heading %s, miss %.0f m, turned back %.0f deg, then along %.0f m, aside %.0f m, learned %s, trim %.4f, ratio %.4f",
                all, f.t - since, cars, lostWay ? "lost" : "ok", miss, off, fore, aside, learns ? "yes" : "no", trim, ratio[BANDS]);
        close(); at = f; if (f.speed > 2) turn(f);
        return out;
    }

    private void learnTrim(double wrong, double all) { trim = Math.max(0.9, Math.min(1.05, trim * (1 + wrong * Math.min(0.5, all / 4000)))); news = true; }

    /** The tunnel road leads to the exit: puts the points on it and compares with the real length. The length is right even in a curved tunnel, so it can be learned from. */
    private List<int[]> joinRoad(TripMeter.Fix f, double all, double length) {
        double ran = all - entered, wrong = ran > 0 ? (length - ran) / ran : 0;
        List<int[]> out = new ArrayList<>();
        double[] last = gap(f, road.at(length));
        for (int i = 0; i < held.size() && along.get(i) <= all; i++) {                         // points past the exit are dropped
            double s = along.get(i) - entered;
            double[] q = s < 0 || ran <= 0 ? raw.get(i) : ease(on(s * length / ran), last, length - s * length / ran);
            held.get(i)[1] = (int) Math.round(q[0] * 1e6); held.get(i)[2] = (int) Math.round(q[1] * 1e6);
            out.add(held.get(i));
        }
        boolean near = Math.abs(wrong) < 0.1, learns = cars == 0 && ran >= 500 && near;
        if (near) gain = length - ran;
        if (learns) learnTrim(wrong, ran);
        if (all >= 50) report = String.format(java.util.Locale.US, "%.0f m, %.0f s, road %.0f m, car positions %d, heading %s, along %.0f m, learned %s, trim %.4f, ratio %.4f, map %d ms",
                all, f.t - since, length, cars, lostWay ? "lost" : "ok", length - ran, learns ? "yes" : "no", trim, ratio[BANDS], road.slow);
        close(); at = f; if (f.speed > 2) turn(f);
        return out;
    }

    /** Stopped without satellites (underground garage). A route driven with a known direction is kept, a straight line drawn without one is dropped. The distance has been counted already. */
    public List<int[]> park() {
        if (!onRoad) for (int i = 0; i < held.size(); i++) { held.get(i)[1] = (int) Math.round(raw.get(i)[0] * 1e6); held.get(i)[2] = (int) Math.round(raw.get(i)[1] * 1e6); }     // when the wrong road was chosen and then dropped
        List<int[]> out = lostWay && !onRoad ? new ArrayList<int[]>() : new ArrayList<>(held);
        if (onRoad) { double[] q = on(travelled - entered); at = copy(at); at.lat = q[0]; at.lon = q[1]; heading = q[2]; onRoad = false; }
        held.clear(); along.clear(); raw.clear(); travelled = blind = 0; tried = -1e9; lostWay = false; start = at;
        cars++;                              // do not learn from a tunnel in which the car stopped
        return out;
    }

    /** The drive changed. */
    public void close() { held.clear(); along.clear(); raw.clear(); travelled = blind = 0; cars = 0; open = lostWay = onRoad = false; if (road != null) road.leave(); }
}
