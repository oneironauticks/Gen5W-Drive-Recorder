package com.oneironauticks.driverecorder;

/**
 * Matches the altitude to the stock navigation: the number shown on the compass of the stock home screen. Does not depend on Android.
 *
 * The navigation reports the altitude once a second. If it stops, the last difference (off) is added to the GPS altitude, so the graph does not jump.
 * The difference at the first navigation altitude is a change of reference and not a climb: it is reported as step, and TripMeter shifts the earlier values with it.
 */
final class Height {
    private static final double FRESH = 3, FAR = 100;          // seconds, m. If they differ by more than this, the navigation is giving an old value or means another place
    private double nav = Double.NaN, at = Double.NEGATIVE_INFINITY;
    private boolean on;
    double off, step;                                          // mean of navigation - GPS (m) / how far the reference moved in this use

    void nav(double alt, double t) { if (alt != 0 && Math.abs(alt) < 9000) { nav = alt; at = t; } }       // also filters NaN. 0 means it does not know yet
    /** The navigation altitude just received. NaN if there is none */
    double nav(double t) { return t - at <= FRESH ? nav : Double.NaN; }

    /** Takes the GPS altitude and gives the altitude to use. Never returns 0, because 0 stands for "no satellites". */
    double use(double gps, double t) {
        double d = nav(t) - gps, v = gps + off;
        step = 0;
        if (Math.abs(d) <= FAR) {
            if (!on) { on = true; step = off = d; }
            off += (d - off) / 50;
            v = nav;
        }
        return v == 0 ? 0.1 : v;
    }
}
