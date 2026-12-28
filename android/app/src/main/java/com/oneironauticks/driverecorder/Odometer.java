package com.oneironauticks.driverecorder;

/**
 * Corrects the distance we measure with the car's odometer (in steps of 100 m). Does not depend on Android.
 *
 * The exact distance is known only at the moment the number changes. Each time, it is compared with what we measured since the last change.
 * If the difference is small (NEAR), our distance is set to match: it then equals the distance on the cluster.
 * If we are far short, the car moved while we could not measure (while the head unit was starting, or without GPS and cluster speed). That distance is added only if it was possible in that time,
 * and only after we have seen this car's odometer change correctly while driving (SURE).
 * In a car where the number does not change while driving, it does nothing.
 */
public final class Odometer {
    private static final double NEAR = 45, FASTEST = 45;       // m, m/s
    private static final int SURE = 10, NONE = 0xffffff;

    private int raw = -1, seen = -1, good;       // raw = value after the last change, seen = value read just before, good = how many times it changed in step with our measurement
    private double since = Double.NaN;           // distance measured since it changed to raw (m). NaN = we do not know when it changed
    private double blind;                        // time we could not measure in between (seconds)

    /** now = value read (-1 if it cannot be read), moved = distance measured since last time (m), unseen = time not measured since last time (seconds). Returns the distance to add (m). */
    public double feed(int now, double moved, double unseen) {
        since += moved; blind += unseen;
        if (now <= 0 || now == NONE) return 0;
        boolean tick = seen > 0 && now != seen && unseen == 0;      // we do not know when it changed while we could not measure, so it is counted at the next change
        seen = now;
        if (raw < 0) { raw = now; since = Double.NaN; }
        if (!tick) return 0;
        double off = (now - raw) * 100.0 - since, most = NEAR + (good >= SURE ? blind * FASTEST : 0);       // if since is unknown, off is NaN too, and none of the cases below apply
        boolean near = Math.abs(off) <= NEAR;
        if (near) good++;
        raw = now; since = 0; blind = 0;
        return near || off > 0 && off <= most ? off : 0;
    }

    /** So that it continues after the ignition was off. Odometer value, distance measured since then, number of matches */
    public String save() { return raw + "," + (Double.isNaN(since) ? -1 : Math.round(since)) + "," + Math.min(good, SURE); }
    /** unseen = time not measured since saving (seconds). NaN if unknown: the distance in between is not ours. */
    public void load(String s, double unseen) { load(s, unseen, 0); }
    /** extra = distance measured since saving (m) */
    public void load(String s, double unseen, double extra) {
        try {
            String[] a = s.split(",");
            good = Integer.parseInt(a[2]);
            if (Double.isNaN(unseen) || Integer.parseInt(a[1]) < 0) return;
            raw = Integer.parseInt(a[0]); since = Integer.parseInt(a[1]) + extra; blind = unseen;
        } catch (RuntimeException e) { good = 0; }       // first time or broken: learn again
    }
    /** The last odometer value from what was saved (in steps of 100 m). 0 if there is none */
    public static int last(String s) { try { return Math.max(0, Integer.parseInt(s.split(",")[0])); } catch (RuntimeException e) { return 0; } }
    public String report() { return good >= SURE ? "ok" : "matched " + good; }
}
