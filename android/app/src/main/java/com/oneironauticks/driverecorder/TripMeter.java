package com.oneironauticks.driverecorder;

/**
 * Takes positions one by one and works out the drive statistics. Does not depend on Android, so it can be tested on a computer.
 *
 * The G values are calculated, not read from a sensor: forward = change of speed, sideways = speed x change of direction. This head unit does not give apps an accelerometer.
 * With one position per 1 second they are averages over 1 second, so speed bumps and sudden shocks are missed and short peaks come out lower than they were.
 */
public final class TripMeter {
    /** One position. t = seconds (not affected by clock changes), speed m/s, direction 0..360. Unknown values are NaN. */
    public static final class Fix {
        public double t, lat, lon, alt = Double.NaN, speed, bearing = Double.NaN, accuracy;
        public double shown = Double.NaN;        // cluster speed at the same time, m/s. This is the speed shown and kept; distance and G are measured with the GPS speed (speed)
        public double step;              // the reference of the altitude moved by this much (Height)
        public boolean dark;             // a position without satellites: worked out by the car (altitude 0) or continued by us (guess)
        public boolean guess;            // continued with the car's speed instead of GPS (Tunnel)
        /** Whether the value froze because there are no satellites. Without satellites this car's GPS gives an altitude of exactly 0 (V040 log. The speed was 0 too, but the car was parked each time, so driving is unknown). Taken as real while driving, it would be a sudden stop, and the distance in the tunnel would be lost.
         * If an altitude remains but the cluster (car, km/h) shows movement and the speed is exactly 0, it is the same case. */
        public boolean lost(boolean parked, double car) { return speed == 0 && (alt == 0 && !parked || car > 10); }
    }

    private static final double G = 9.80665;
    private static final double STILL = 0.8;          // m/s. Slower than this counts as standing (positions jitter while standing)
    private static final double MAX_JUMP = 12;        // m/s². A faster change of speed is a wrong value
    private static final double MAX_G = 1.5;
    private static final double CLIMB_STEP = 3;       // m. Altitude jitter up to this is not counted as a climb. At the end at most this much is missing

    // Totals (Store saves and restores them as they are)
    public double distance, moving, maxSpeed, climbed, descended;
    public double minAlt = Double.NaN, maxAlt = Double.NaN;
    public double gAccel, gBrake, gLeft, gRight, gMax;

    // Values now
    public double speed, alt = Double.NaN;       // speed = cluster speed, or GPS speed if unknown
    /** G now. Forward: speeding up is +. Sideways: the direction the car turns, not the way the body leans: a right turn is +. */
    public double gLong, gLat;

    private Fix last, gRef;
    private double altRef = Double.NaN;
    private int jumps;

    /** true if the value can be used. */
    public boolean feed(Fix f) {
        if (f.accuracy > 60) return false;
        if (last == null) { accept(f); gRef = f.guess ? null : f; speed = shown(f); altitude(f, 1); return true; }
        double dt = f.t - last.t;
        if (dt <= 0) return false;
        double v = still(f.speed);
        // dropped if the speed or the position jumps in an impossible way. After three in a row, that side is taken as real
        boolean back = last.guess || last.dark && !f.dark;       // satellites are back: a jump by the error built up is expected
        boolean wild = !f.guess && !back && dt < 5 && (Math.abs(f.speed - last.speed) / dt > MAX_JUMP || !last.dark && metres(last, f) > (Math.max(f.speed, last.speed) + 10) * dt * 2 + 100);
        if (wild && ++jumps < 3) return false;
        if (wild) { jumps = 0; last = f; gRef = null; speed = shown(f); return true; }        // start again at the new place: the distance in between is not counted
        jumps = 0;

        if (dt <= 5) {
            distance += (v + still(last.speed)) / 2 * dt;     // less affected by jitter than the distance between positions
            if (Double.isNaN(f.shown) ? v > 0 : f.shown > 0) moving += dt;        // with the car's speed if known: GPS jitters and misses slow movement
        } else {                                              // lost for a moment: fill in with the straight distance
            double d = metres(last, f);
            if (d / dt > STILL && d / dt < 70) { distance += d; moving += dt; }
        }
        speed = shown(f);
        if (speed > maxSpeed) maxSpeed = speed;
        altitude(f, dt);
        force(f);
        accept(f);
        return true;
    }

    private void accept(Fix f) { last = f; }

    private void force(Fix f) {
        if (f.guess || gRef == null || gRef.dark != f.dark) { gRef = f.guess ? null : f; gLong = gLat = 0; return; }       // the cluster speed comes in steps of 0.5 km/h, so no G from it
        double dt = f.t - gRef.t;
        if (dt < 0.45) return;                               // when positions come often, collect about 0.5 seconds before calculating to keep the jitter low
        Fix a = gRef;
        gRef = f;
        gLong = gLat = 0;
        if (dt > 2.5) return;
        double v0 = still(a.speed), v1 = still(f.speed), along = v0 == 0 && v1 == 0 ? 0 : (f.speed - a.speed) / dt / G, side = 0;       // measured against a speed just before stopping that was cut to 0, G would come out too large
        if (v0 > 4 && v1 > 4 && !Double.isNaN(a.bearing) && !Double.isNaN(f.bearing)) {
            double turn = ((f.bearing - a.bearing + 540) % 360) - 180;
            side = (v0 + v1) / 2 * Math.toRadians(turn) / dt / G;
        }
        if (Math.abs(along) > MAX_G || Math.abs(side) > MAX_G) return;
        gLong = along;
        gLat = side;
        gAccel = Math.max(gAccel, along);
        gBrake = Math.max(gBrake, -along);
        gRight = Math.max(gRight, side);
        gLeft = Math.max(gLeft, -side);
        gMax = Math.max(gMax, Math.hypot(along, side));
    }

    private void altitude(Fix f, double dt) {
        if (f.step != 0) { alt += f.step; altRef += f.step; minAlt += f.step; maxAlt += f.step; }
        if (Double.isNaN(f.alt) || f.alt == 0) return;       // without satellites (tunnel, underground) this car's GPS gives an altitude of exactly 0 (V040 log)
        alt = Double.isNaN(alt) ? f.alt : alt + (f.alt - alt) * Math.min(1, dt / 6);     // GPS altitude jitters, so it is smoothed over about 6 seconds
        minAlt = Double.isNaN(minAlt) ? alt : Math.min(minAlt, alt);
        maxAlt = Double.isNaN(maxAlt) ? alt : Math.max(maxAlt, alt);
        if (Double.isNaN(altRef)) altRef = alt;
        if (speed == 0) return;                              // a change while standing is jitter
        double d = alt - altRef;
        if (d >= CLIMB_STEP) { climbed += d; altRef = alt; }
        else if (d <= -CLIMB_STEP) { descended -= d; altRef = alt; }
    }

    private static double shown(Fix f) { return still(Double.isNaN(f.shown) ? f.speed : f.shown); }
    private static double still(double v) { return v < STILL ? 0 : v; }

    /** Straight distance between two positions (m). */
    public static double metres(Fix a, Fix b) {
        double la = Math.toRadians(a.lat), lb = Math.toRadians(b.lat), dLat = lb - la, dLon = Math.toRadians(b.lon - a.lon);
        double h = Math.pow(Math.sin(dLat / 2), 2) + Math.cos(la) * Math.cos(lb) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * 6371000 * Math.asin(Math.min(1, Math.sqrt(h)));
    }
}
