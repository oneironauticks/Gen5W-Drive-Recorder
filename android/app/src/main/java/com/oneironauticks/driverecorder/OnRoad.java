package com.oneironauticks.driverecorder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Shows the drive that is being recorded on the roads of the map: gives Follow each position and the net of roads around it, and keeps for every recorded point how far it has to be moved to lie on its road.
 * What is recorded does not change. If something goes wrong in here, the drive is shown as it was measured, and the recording goes on. On the recorder's thread. Does not depend on Android.
 */
abstract class OnRoad {
    /** A point has three numbers more than are recorded (Store.POINT): its place on the road, latitude and longitude, and its number in the record. -1 while it has none, because the tunnel still holds it */
    static int[] point(int sec, double lat, double lon, int alt, int speed) { return new int[] { sec, (int) Math.round(lat * 1e6), (int) Math.round(lon * 1e6), alt, speed, Follow.NONE, Follow.NONE, -1 }; }
    /** The point as it is shown: the five numbers, at its place on the road */
    static int[] shown(int[] p) { int[] q = Arrays.copyOf(p, Store.POINT); if (p[5] != Follow.NONE) { q[1] = p[5]; q[2] = p[6]; } return q; }

    private static final double WANT = 600, AGAIN = 30;       // m: closer than this to the edge of the net, the next one is read / seconds: if there was no road at all, looks again after this. The map may not have been there yet
    private final Follow follow = new Follow(2, 4.5) { @Override void placed(int[] p) { keep(p); OnRoad.this.placed(shown(p)); } };
    private boolean reading, broken; private double next;
    private int[] moved = {}; private int n;                     // for each recorded point: north, east, degrees x 1,000,000
    private int nets, lat; private long slow;                         // for the log: nets read in this drive, and the longest time one took (ms)

    /** Reads the net around this place on another thread and hands it to net on this one, null if that did not work */
    abstract void read(double lat, double lon);
    /** A point has got its final place (shown). In the order in which they were added */
    abstract void placed(int[] p);
    abstract void note(String line);

    /** A new drive, or one that goes on after before points */
    void begin(int before) { broken = false; follow.leave(); n = before; moved = new int[2 * before + 512]; nets = 0; slow = 0; }
    /** What read has found, at time t (seconds, the clock of the positions). ms = how long it took */
    void net(Streets s, double t, long ms) {
        reading = false; next = s == null || s.pieces == 0 ? t + AGAIN : 0; nets++; slow = Math.max(slow, ms);
        if (s != null && !broken) try { follow.net(s); } catch (RuntimeException e) { broke(e); }
    }
    /** Each position, with the distance driven since the one before (m) */
    void move(TripMeter.Fix f, double metres) {
        Streets s = follow.net(); lat = (int) (f.lat * 1e6);
        if (s == null || s.pieces == 0 || s.room(f.lat, f.lon) < WANT) want(f);
        if (!broken) try { follow.move(f.lat, f.lon, f.speed > 2 ? f.bearing : Double.NaN, f.speed, metres); } catch (RuntimeException e) { broke(e); }
    }
    private void want(TripMeter.Fix f) { if (!reading && !broken && f.t >= next) { reading = true; read(f.lat, f.lon); } }
    /** A position while nobody is looking and nothing is recorded. The first net is read all the same, so that it is there when the car departs */
    void rest(TripMeter.Fix f) { follow.leave(); if (follow.net() == null) want(f); }
    /** A point of the drive at the present place. placed is called for it now or later */
    void add(int[] p) { try { follow.add(p); } catch (RuntimeException e) { broke(e); } }
    /** The point has gone into the record, and has no place there yet. One that comes from a tunnel had one, but the tunnel has moved it since (Tunnel.join): it gets a new one from put */
    void recorded(int[] p) { p[7] = n++; if (2 * n > moved.length) moved = Arrays.copyOf(moved, 4 * n); }
    /** How many points are in the record */
    int count() { return n; }
    private static double metres(int north, int east, int lat) { return Math.hypot(north, east * Math.cos(Math.toRadians(lat / 1e6))) * .111195; }
    private void keep(int[] p) { if (p[7] >= 0) Follow.by(p, moved, p[7]); }
    /** Everything that waits gets its final place now */
    void settle() { try { follow.settle(); } catch (RuntimeException e) { broke(e); } }

    /** The place of the car on its road { latitude, longitude }, null if it is beside every road */
    double[] now() { try { return follow.now(); } catch (RuntimeException e) { broke(e); return null; } }
    /** The points without a final place, as they are most likely now (shown) */
    List<int[]> open() {
        List<int[]> all = new ArrayList<>();
        try { for (int[] p : follow.open()) all.add(shown(p)); } catch (RuntimeException e) { all.clear(); broke(e); }
        return all;
    }
    int waiting() { return follow.waiting(); }
    /** How far each recorded point has to be moved to lie on its road (Follow.by). 0, 0 also while that is not known yet */
    int[] moved() { return Arrays.copyOf(moved, 2 * n); }
    /** The same, worked out from the record (Follow.whole) for the points from number first on: those from before the app came back, or those of a tunnel */
    void put(int first, int[] by) { System.arraycopy(by, 0, moved, 2 * first, Math.min(by.length, 2 * (n - first))); }

    private void broke(RuntimeException e) { broken = true; note("roads: given up for this drive: " + e); follow.leave(); }

    /**
     * One line about the drive, without the points that have no final place yet: how much of it was on a road of the map, how far beside it the car was measured, and how often it was beside every road.
     * The points of a tunnel are right on the road from the start and say nothing about that distance. No coordinates
     */
    String report() {
        int all = Math.max(0, n - waiting()), on = 0, k = 0, off = 0; double[] far = new double[all]; boolean was = true;
        for (int i = 0; i < all; i++) { double d = metres(moved[2 * i], moved[2 * i + 1], lat); if (d > .2) far[k++] = d; if (d > 0) on++; else if (was) off++; was = d > 0; }
        Arrays.sort(far, 0, k);
        return "roads: " + (all == 0 ? 0 : 100 * on / all) + " % of " + all + " points on a road" + (k == 0 ? "" : ", moved " + Math.round(far[k / 2] * 10) / 10.0 + " m (half) and " + Math.round(far[k * 95 / 100] * 10) / 10.0 + " m (95 %)") + ", left alone " + off + " times, " + nets + " nets read, longest " + slow + " ms";
    }
}
