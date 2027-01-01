package com.oneironauticks.driverecorder;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;

/** The numbers and the route of one drive. Shared by this drive (Live) and the history. */
class Trip implements Cloneable {
    static final int NO_ALT = Integer.MIN_VALUE;
    static final double NONE = Double.NaN;

    long id = -1, start, stop;
    boolean gear;
    /** This drive lasts until the ignition goes off, with all the standing in P (Recorder.idling) */
    boolean idle;
    /** The cluster has given its final efficiency for this drive (Recorder.ask), and used follows from it */
    boolean car;
    double sec, distance, moving, driving, maxSpeed, climbed, descended, used = NONE, eff = NONE, regen = NONE, soc0 = NONE, soc = NONE;
    final double[] uses = new double[4];                   // drivetrain, climate, electronics, battery care (Wh)

    /** The route: seconds, latitude, longitude (degrees x 1,000,000), altitude (x 10), speed (km/h). Values up to n never change (another thread may be reading them). If the route changes, new arrays are made */
    int[] t = {}, la = {}, lo = {}, high = {};
    float[] v = {};
    int n;

    /** As it is now, for another thread. The arrays are the same ones: they are never changed, only replaced */
    final Trip copy() { try { return (Trip) clone(); } catch (CloneNotSupportedException e) { throw new AssertionError(e); } }

    /** The numbers sent by the recorder. The signal of this drive and the saved record use the same names */
    final void numbers(JSONObject o) {
        start = o.optLong("start"); gear = o.optInt("gear") == 1; car = o.optString("method").equals("car"); idle = car || o.optString("method").equals("idle");
        distance = o.optDouble("distance", 0); moving = o.optDouble("moving", 0); driving = o.optDouble("driving", 0);
        maxSpeed = o.optDouble("maxSpeed", 0); climbed = o.optDouble("climbed", 0); descended = o.optDouble("descended", 0);
        used = o.optDouble("used", NONE); eff = o.optDouble("eff", NONE); regen = o.optDouble("regen", NONE); soc0 = o.optDouble("soc0", NONE); soc = o.optDouble("soc", NONE);
        String[] k = { "motor", "climate", "elec", "battery" };
        for (int i = 0; i < 4; i++) uses[i] = Math.max(0, o.optDouble(k[i], 0));
    }
    /** Only the finished drives in the answer to Recorder.ask("trips"), newest first */
    static Trip[] saved(String text) { try { return saved(new JSONArray(text.isEmpty() ? "[]" : text)); } catch (JSONException e) { return new Trip[0]; } }
    static Trip[] saved(JSONArray a) {
        try {
            Trip[] all = new Trip[a.length()]; int n = 0;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i); if (o.optInt("open") != 0) continue;
                Trip t = all[n++] = new Trip(); t.numbers(o); t.id = o.optLong("id"); t.stop = o.optLong("stop"); t.sec = (t.stop - t.start) / 1000.0;
            }
            all = Arrays.copyOf(all, n);
            Arrays.sort(all, new java.util.Comparator<Trip>() { @Override public int compare(Trip a, Trip b) { return Long.compare(b.start, a.start); } });       // in some records, number and date are not in the same order
            return all;
        } catch (JSONException e) { return new Trip[0]; }
    }

    final void empty() { n = 0; t = la = lo = high = new int[0]; v = new float[0]; }
    final void add(int[] a, int from) {
        int more = (a.length - from) / 5;
        if (n + more > t.length) { int size = (n + more) * 3 / 2 + 64; t = Arrays.copyOf(t, size); la = Arrays.copyOf(la, size); lo = Arrays.copyOf(lo, size); high = Arrays.copyOf(high, size); v = Arrays.copyOf(v, size); }
        for (int i = from; i + 4 < a.length; i += 5, n++) { t[n] = a[i]; la[n] = a[i + 1]; lo[n] = a[i + 2]; high[n] = a[i + 3]; v[n] = a[i + 4] * 0.036f; }
    }
    static int[] points(JSONArray a) { int[] p = new int[a.length() / 5 * 5]; for (int i = 0; i < p.length; i++) p[i] = a.isNull(i) ? NO_ALT : a.optInt(i); return p; }
    /** The answer to Recorder.ask("track"). Thousands of numbers, so it is unpacked on the recorder thread */
    static int[] points(String text) { try { return points(new JSONArray(text.isEmpty() ? "[]" : text)); } catch (JSONException e) { return new int[0]; } }

    /** Share by use, %. Like the stock energy tab, the largest one gets the remainder, so it always adds up to 100 */
    final int[] shares() {
        double sum = 0; int big = 0, left = 100; for (int i = 0; i < 4; i++) { sum += uses[i]; if (uses[i] > uses[big]) big = i; }
        int[] p = new int[4]; if (!(sum > 0)) return p;
        for (int i = 0; i < 4; i++) if (i != big) left -= p[i] = (int) Math.round(uses[i] / sum * 100);
        p[big] = left; return p;
    }

    /** The time to show (seconds): while not in P. Only records without a gear and without any movement show the elapsed time as it is */
    double time() { return gear || driving > 0 ? driving : sec; }
    /** Speeds in the unit on the screen */
    int top() { return Units.now.dial(maxSpeed * 3.6); }
    int average() { return driving > 0 ? (int) Math.round(Units.now.speed(distance / driving * 3.6)) : 0; }
    /** km/kWh. This drive: the number the recorder sends (eff). History: distance / energy used, also for a short drive, so that it is the number seen while driving. NONE if hardly any energy was used */
    double efficiency() { return !Double.isNaN(eff) ? eff : used > 20 ? Math.min(99.9, distance / used) : NONE; }
    /** The same in the unit on the screen. 99.9 km/kWh only means hardly any energy: in kWh/100km the number comes from the energy itself then */
    double shown() {
        double e = efficiency(); if (Double.isNaN(e)) return e;
        if (Units.now == Units.PER_100) e = e <= 0 ? used > 20 ? 99.9 : 0 : e < 99.9 ? 100 / e : used > 0 && distance > 0 ? 100 * used / distance : 0; else if (e < 99.9) e = Units.now.eff(e);
        return Math.min(99.9, e);
    }
    /** The same for the drives of a day or a month (trend). NONE if they are too short together, because it means nothing then */
    static double efficiency(double m, double wh) { return wh > 20 && m >= 500 ? Math.min(99, m / wh) : NONE; }
}
