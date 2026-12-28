package com.oneironauticks.driverecorder;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** The math of the efficiency trend: puts the drives into boxes by day (by month for the year). Does not depend on Android's drawing */
final class Slots {
    static final int WEEK = 0, MONTH = 1, YEAR = 2;
    private static final int[] COUNT = { 7, 30, 12 };
    private Slots() { }

    /** One drive: number, start time, distance m, energy used Wh */
    static final class Use { final long id, start; final double m, wh; Use(long id, long start, double m, double wh) { this.id = id; this.start = start; this.m = m; this.wh = wh; } }
    /** One box of the graph. eff is NONE if there was no driving or too little */
    static final class Slot { long from; double m, wh, eff = Trip.NONE; boolean known() { return !Double.isNaN(eff); } }

    /** The answer to Recorder.ask("usage"): [number, start, distance, energy, number, ...] */
    static List<Use> uses(String text) {
        List<Use> all = new ArrayList<>();
        try { JSONArray a = new JSONArray(text.isEmpty() ? "[]" : text); for (int i = 0; i + 3 < a.length(); i += 4) all.add(new Use(a.getLong(i), a.getLong(i + 1), a.getDouble(i + 2), a.getDouble(i + 3))); } catch (JSONException e) { all.clear(); }
        return all;
    }

    /** 7 days, 30 days or 12 months up to today. The efficiency is total distance / total energy, not the mean of the daily values */
    static Slot[] slots(List<Use> uses, int period, long now) {
        int n = COUNT[period]; Slot[] all = new Slot[n]; long end = 0;
        for (int i = 0; i <= n; i++) { Calendar c = midnight(now); if (period == YEAR) { c.set(Calendar.DAY_OF_MONTH, 1); c.add(Calendar.MONTH, i - n + 1); } else c.add(Calendar.DAY_OF_MONTH, i - n + 1); if (i == n) end = c.getTimeInMillis(); else (all[i] = new Slot()).from = c.getTimeInMillis(); }
        for (Use u : uses) {
            if (u.start >= end || u.start < all[0].from) continue;          // recorded while the car's clock was wrong, or from an earlier period
            int i = n - 1; while (u.start < all[i].from) i--;
            all[i].m += u.m; all[i].wh += u.wh;
        }
        for (Slot s : all) s.eff = Trip.efficiency(s.m, s.wh);
        return all;
    }
    private static Calendar midnight(long ms) { Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms); c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0); return c; }
    /** Several boxes together: { distance, energy, efficiency } */
    static double[] sum(Slot[] all) { double m = 0, wh = 0; for (Slot s : all) { m += s.m; wh += s.wh; } return new double[] { m, wh, Trip.efficiency(m, wh) }; }
    /** last day of the period just before */
    static long before(int period, long now) { Calendar c = midnight(now); if (period == YEAR) { c.set(Calendar.DAY_OF_MONTH, 1); c.add(Calendar.YEAR, -1); } else c.add(Calendar.DAY_OF_MONTH, -COUNT[period]); return c.getTimeInMillis(); }

    /** Marks on the vertical axis: up to four, in steps of 1, 2 or 5 */
    static int[] ticks(double min, double max) {
        int step = 100; for (int s : new int[] { 1, 2, 5, 10, 20, 50 }) if (Math.ceil(max / s) - Math.floor(min / s) <= 4) { step = s; break; }
        int lo = (int) Math.floor(min / step), hi = Math.max(lo + 1, (int) Math.ceil(max / step)); int[] t = new int[hi - lo + 1];
        for (int i = 0; i < t.length; i++) t[i] = (lo + i) * step;
        return t;
    }
    /** For each piece of a smooth line through all points: { two control points, end point }. It never goes beyond the values of the two points, so it invents no peaks (monotone cubic, degree 3) */
    static float[][] smooth(float[] x, float[] y, int n) {
        float[][] out = new float[Math.max(0, n - 1)][]; float[] d = new float[Math.max(1, n)], m = new float[n];
        for (int i = 0; i + 1 < n; i++) d[i] = (y[i + 1] - y[i]) / (x[i + 1] - x[i]);
        for (int i = 0; i < n; i++) m[i] = n < 2 ? 0 : i == 0 ? d[0] : i == n - 1 ? d[n - 2] : d[i - 1] * d[i] <= 0 ? 0 : 2 * d[i - 1] * d[i] / (d[i - 1] + d[i]);
        for (int i = 1; i < n; i++) { float h = (x[i] - x[i - 1]) / 3; out[i - 1] = new float[] { x[i - 1] + h, y[i - 1] + m[i - 1] * h, x[i] - h, y[i] - m[i] * h, x[i], y[i] }; }
        return out;
    }

    /** The box to show when box k is pressed. Boxes without driving are skipped: the next one in the direction of movement (from at), or else the nearest. -1 if there is none with driving */
    static int pick(Slot[] all, int k, int at) {
        if (Math.abs(k - at) == 1) for (int i = k; i >= 0 && i < all.length; i += k - at) if (all[i].known()) return i;
        for (int far = 0; far < all.length; far++) for (int i : new int[] { k - far, k + far }) if (i >= 0 && i < all.length && all[i].known()) return i;
        return -1;
    }
}
