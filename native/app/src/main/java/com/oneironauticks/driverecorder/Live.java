package com.oneironauticks.driverecorder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;

/** Collects what the recorder (Recorder) sends in a form that is easy for the screen to use. Only touched on the main thread. */
final class Live extends Trip {
    private static final int LONG = 3000;                  // with more points than this, fetch again a version thinned with its shape kept
    private int most = LONG;                               // the same for this drive. A very long one still has more after being thinned (Recorder.track), and must not be fetched with every position

    /** position: heard at least once / fixed / being worked out without GPS */
    boolean heard, fix, guess, placed;
    /** Valet mode: the route is not shown */
    boolean valetOn;
    double lat, lon, alt = NONE;
    float dir = -1;
    /** Cluster speed and GPS speed (km/h). -1 if unknown */
    double kmh = -1, gps = -1;
    /** Power in use now, kW: drivetrain (negative with regen), climate, electronics, battery care. kw = their sum, NONE if unknown. Also comes while not recording */
    final double[] now = new double[4];
    double kw = NONE;
    /** Power coming in while charging, kW (-1 = charging, but the value cannot be read). NONE when not charging. Only shown: not part of the numbers of the drive */
    double charge = NONE;

    boolean on, parked;
    /** The car's storage is full: the drive is only in memory for now */
    boolean unsaved;
    /** A message shown for a moment (just saved). null if there is none */
    String note;
    /** What the guidance on the cluster says. null while there is no guidance */
    Turn turn;
    /** From the stock map (Cluster.limit): the speed limit of this road, 0 if unknown. The kind of the camera ahead, 0 without one, and how far it is, empty if unknown. Where the average speed is checked, how far the end of that section is */
    int limit, camera; String away = "";
    static final int SPEED = 1, LIGHT = 6, BOTH = 5;
    /** The stock map warns that the car is too fast for the camera */
    boolean fast;
    /** The points after the route, up to the car: their places on the roads can still change (OnRoad), so they come anew with each position */
    Trip open = new Trip(); private int[] last = {};
    /** How many points of the route and of open the car on the screen has passed. A new point is drawn only when the position after it has come: the line must not run ahead of the car */
    int ready, after;
    private long made = -1;

    /** Takes in a signal. true if the route has to be fetched again: Recorder.ask("track", id), then merge */
    boolean take(String type, JSONObject o) {
        if (type.equals("speed")) kmh = o.optDouble("kmh", -1);
        else if (type.equals("power")) { JSONArray a = o.optJSONArray("now"); kw = a == null ? NONE : 0; if (a != null) for (int i = 0; i < 4; i++) kw += now[i] = a.optDouble(i, NONE); charge = o.optDouble("charge", NONE); }
        else if (type.equals("guide")) turn = Turn.of(o);
        else if (type.equals("limit")) { limit = o.optInt("limit"); camera = o.optInt("camera"); fast = o.optBoolean("fast"); away = o.has("far") ? o.optString("far") + " " + o.optString("unit") : ""; }
        else if (type.equals("trip")) return trip(o);
        else if (type.equals("pos")) return pos(o);
        return false;
    }

    private boolean trip(JSONObject o) {
        on = o.optBoolean("on");
        long was = id;
        id = on ? o.optLong("id") : -1;
        numbers(o); parked = o.optBoolean("parked"); unsaved = on && o.optBoolean("unsaved"); sec = o.optDouble("sec", 0);
        if (id == was) return false;
        empty(); open(new int[0]); ready = after = 0; made = -1; most = LONG;
        return on;
    }

    private boolean pos(JSONObject o) {
        heard = true;
        fix = o.optBoolean("fix"); guess = o.optBoolean("guess");
        if (o.has("lat")) { lat = o.optDouble("lat") / 1e6; lon = o.optDouble("lon") / 1e6; placed = true; }
        gps = fix ? o.optDouble("kmh", 0) : -1; alt = o.optDouble("alt", NONE); dir = (float) o.optDouble("dir", -1);
        JSONArray path = o.optJSONArray("path");
        ready = n; after = open.n;
        if (!on || path == null) return false;
        long now = o.optLong("made"), there = made + open.n; boolean missed = o.optBoolean("redo") || now - path.length() / 5 != made;       // the part driven while the screen was in the background is fetched from what was saved
        made = now; open(o.has("open") ? points(o.optJSONArray("open")) : new int[0]);
        if (missed) { after = 0; return true; }
        add(points(path), 0);
        ready = n - (int) Math.max(0, now - there); after = (int) Math.max(0, Math.min(open.n, there - now));
        if (n <= most) return false;
        most = 2 * n;                                      // the answer is on its way
        return true;
    }
    private void open(int[] a) { if (Arrays.equals(a, last)) return; last = a; open = new Trip(); open.add(a, 0); }

    /** A saved route came in. Points that arrived meanwhile go at the end. Dropped if it belongs to another drive */
    void merge(long trip, int[] a) {
        if (trip != id) return;
        int end = a.length < 5 ? -1 : a[a.length - 5], keep = 0;
        while (keep < n && t[keep] <= end) keep++;
        int[] later = new int[(n - keep) * 5];
        for (int i = keep, k = 0; i < n; i++) { later[k++] = t[i]; later[k++] = la[i]; later[k++] = lo[i]; later[k++] = high[i]; later[k++] = Math.round(v[i] / 0.036f); }
        empty();
        add(a, 0); add(later, 0); ready = n; after = open.n; most = Math.max(LONG, 2 * n);
    }
    /** In the unit on the screen */
    int speed() { return kmh >= 0 ? Units.now.dial(kmh) : gps < 0 ? -1 : (int) Math.round(Units.now.speed(gps)); }
}
