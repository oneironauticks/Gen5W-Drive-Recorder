package com.oneironauticks.driverecorder;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * The drive records (SQLite inside the app). Positions are personal data, so they leave the app only through a share the user presses (photo, GPX).
 * About 10 positions are collected and written as one block. After a sudden power cut, everything up to the last block is kept.
 */
final class Store extends SQLiteOpenHelper {
    static final int POINT = 5;      // One point in a block: seconds since start, latitude x1e6, longitude x1e6, altitude dm, speed cm/s
    static final int NO_ALT = Gpx.NO_ALT;
    private static final String[] METER = { "distance", "moving", "maxSpeed", "climbed", "descended", "minAlt", "maxAlt", "gAccel", "gBrake", "gLeft", "gRight", "gMax",
            "driving", "used", "total", "motor", "regen", "climate", "elec", "battery", "remain0", "remain", "soc0", "soc" };

    Store(Context c) { super(c, "drive.db", null, 1); setWriteAheadLoggingEnabled(true); }

    @Override public void onCreate(SQLiteDatabase d) {
        StringBuilder s = new StringBuilder("CREATE TABLE trip (id INTEGER PRIMARY KEY AUTOINCREMENT, start INTEGER, stop INTEGER, open INTEGER, gear INTEGER, method TEXT");
        for (String m : METER) s.append(", ").append(m).append(" REAL");
        d.execSQL(s.append(")").toString());
        d.execSQL("CREATE TABLE chunk (trip INTEGER, seq INTEGER, data BLOB, PRIMARY KEY (trip, seq))");
    }
    @Override public void onUpgrade(SQLiteDatabase d, int a, int b) { }
    /** road came with 1.0.6. The version of the file stays the same, because Android would not let an older app open a newer one. If there is no room for it, the drives are shown as they were measured */
    @Override public void onOpen(SQLiteDatabase d) { try { d.execSQL("CREATE TABLE IF NOT EXISTS road (trip INTEGER PRIMARY KEY, maps INTEGER, data BLOB)"); } catch (RuntimeException e) { Log.w("Recorder", "no table for the roads", e); } }

    long begin(long start) {
        closeAll();              // only one is being recorded. One whose end could not be written (storage full) may still be open
        ContentValues v = new ContentValues();
        v.put("start", start); v.put("stop", start); v.put("open", 1);
        return getWritableDatabase().insertOrThrow("trip", null, v);
    }

    private static final int BLOCK = 1000 * POINT;        // one row can only be read back up to about 2 MB
    /** Writes the collected points together with the statistics so far. Only the statistics if points is empty. The start time changes when the car's clock is set. */
    void save(long id, long start, long stop, boolean open, boolean gear, double driving, TripMeter m, EnergyMeter e, int[] points, int count) {
        ContentValues v = new ContentValues();
        v.put("start", start); v.put("stop", stop); v.put("open", open ? 1 : 0); v.put("gear", gear ? 1 : 0); v.put("method", e.by);
        double[] x = { m.distance, m.moving, m.maxSpeed, m.climbed, m.descended, m.minAlt, m.maxAlt, m.gAccel, m.gBrake, m.gLeft, m.gRight, m.gMax,
                driving, e.used, e.total, e.motor, e.regen, e.climate, e.elec, e.battery, e.remain0, e.remain, e.soc0, e.soc };
        for (int i = 0; i < x.length; i++) if (Double.isNaN(x[i])) v.putNull(METER[i]); else v.put(METER[i], x[i]);
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransaction();
        try {
            d.update("trip", v, "id=" + id, null);
            for (int at = 0; at < count; at += BLOCK) {
                int n = Math.min(BLOCK, count - at); ByteBuffer b = ByteBuffer.allocate(n * 4);
                for (int i = 0; i < n; i++) b.putInt(points[at + i]);
                d.execSQL("INSERT INTO chunk SELECT ?1, IFNULL(MAX(seq), 0) + 1, ?2 FROM chunk WHERE trip = ?1", new Object[] { id, b.array() });
            }
            d.setTransactionSuccessful();
        } finally { d.endTransaction(); }
    }

    static final class Open { long id, start, stop; double driving; TripMeter meter; EnergyMeter energy; }

    /** A recording that was not finished (power cut). null if there is none. */
    Open open() {
        Cursor c = getReadableDatabase().rawQuery("SELECT * FROM trip WHERE open = 1 ORDER BY id DESC LIMIT 1", null);
        try {
            if (!c.moveToFirst()) return null;
            Open o = new Open();
            o.id = c.getLong(c.getColumnIndex("id")); o.start = c.getLong(c.getColumnIndex("start")); o.stop = c.getLong(c.getColumnIndex("stop"));
            TripMeter m = o.meter = new TripMeter();
            m.distance = real(c, 0); m.moving = real(c, 1); m.maxSpeed = real(c, 2); m.climbed = real(c, 3); m.descended = real(c, 4); m.minAlt = real(c, 5); m.maxAlt = real(c, 6);
            m.gAccel = real(c, 7); m.gBrake = real(c, 8); m.gLeft = real(c, 9); m.gRight = real(c, 10); m.gMax = real(c, 11);
            o.energy = energy(c);
            o.driving = real(c, 12);
            if (Double.isNaN(m.distance)) { o.meter = new TripMeter(); o.driving = 0; }
            return o;
        } finally { c.close(); }
    }
    private static EnergyMeter energy(Cursor c) {
        EnergyMeter e = new EnergyMeter(); double t = real(c, 12); if (t > 0) e.driving = t;
        e.used = real(c, 13); e.total = real(c, 14); e.motor = real(c, 15); e.regen = real(c, 16); e.climate = real(c, 17); e.elec = real(c, 18); e.battery = real(c, 19);
        e.remain0 = real(c, 20); e.remain = real(c, 21); e.soc0 = real(c, 22); e.soc = real(c, 23);
        return e;
    }
    /**
     * Gives a finished drive the final efficiency of the cluster (Vehicle.last). The energy used follows from it, so that every screen shows the same number. Returns a line for the log with what was measured, or null if there is no such drive.
     * ids = one drive, or several (1+2) the cluster counted as one: each of them gets the number. If it is far from what was measured over all of them, it belongs to something else and they stay as they are.
     * loss learns from it, so that the next drive shows the number of the cluster on the way already. Not from a drive with charging on the way, or one where the battery was heard: there the counters did not make the number.
     */
    String confirm(String ids, double eff, EnergyMeter.Loss loss) {
        SQLiteDatabase d = getWritableDatabase(); String which = " WHERE open = 0 AND id IN (" + ids.replace('+', ',') + ")";
        double m = 0, used = 0, left = 0, total = 0, items = 0, driven = 0; int n = 0;
        Cursor c = d.rawQuery("SELECT * FROM trip" + which, null);
        try {
            while (c.moveToNext()) {
                if (!Recorder.IDLE.equals(c.getString(c.getColumnIndex("method")))) return null;
                EnergyMeter e = energy(c); m += real(c, 0); used += e.used; left += e.remain0 - e.remain; total += e.total; items += e.parts(); driven += e.driven(); n++;
            }
        } finally { c.close(); }
        if (n == 0) return null;
        double own = m / used, part = loss.part, gap = m / eff - items; boolean fits = own > eff / 2 && own < eff * 2, all = Math.abs(items + part * driven - used) < 1;
        if (fits) { d.execSQL("UPDATE trip SET used = distance / " + eff + ", method = '" + Recorder.CAR + "'" + which); if (all) loss.learn(driven, gap); }
        return "the cluster gives the last " + (n > 1 ? n + " drives " : "drive ") + two(eff) + " km/kWh" + (fits ? "" : ", not taken") + ". Measured over " + Math.round(m) + " m: " + two(own) + " by the app (" + Math.round(used) + " Wh), " + two(m / left) + " by the battery, " + two(m / total) + " by the total output"
                + (driven > 0 ? ". Lost on the way: " + EnergyMeter.percent(gap / driven) + " of " + Math.round(driven) + " Wh, counted with " + EnergyMeter.percent(part) + ", from now on " + EnergyMeter.percent(loss.part) : "");
    }
    private static String two(double v) { return Double.isNaN(v) || Double.isInfinite(v) ? "none" : String.valueOf(Math.round(v * 100) / 100.0); }
    /**
     * Once after the update: works out the energy of older drives in the way it is counted now (EnergyMeter). Up to 1.0.4 it was distance / the efficiency the car sends, and that one belongs to the drive before.
     * 1.0.5 had no part for the time and another share of the loss (was). Its numbers move by the difference only, so that what was taken off for P or for charging stays off.
     */
    void mend(double was) {
        SQLiteDatabase d = getWritableDatabase();
        Cursor c = d.rawQuery("SELECT * FROM trip WHERE method IN ('cluster', 'items', '" + Recorder.IDLE + "')", null);
        try {
            while (c.moveToNext()) {
                EnergyMeter e = energy(c); boolean old = "cluster".equals(c.getString(c.getColumnIndex("method"))); double had = e.used;
                e.count(); if (e.by.isEmpty() || !old && !e.by.equals("items")) continue;
                ContentValues v = new ContentValues(); v.put("used", old ? e.used : e.used + had - e.plain(was)); if (old) v.put("method", e.by);
                d.update("trip", v, "id=" + c.getLong(c.getColumnIndex("id")), null);
            }
        } finally { c.close(); }
    }
    private static double real(Cursor c, int i) { int k = c.getColumnIndex(METER[i]); return c.isNull(k) ? Double.NaN : c.getDouble(k); }

    void closeAll() { getWritableDatabase().execSQL("UPDATE trip SET open = 0 WHERE open = 1"); }

    void delete(long id) {
        SQLiteDatabase d = getWritableDatabase();
        d.execSQL("DELETE FROM chunk WHERE trip = " + id);
        d.execSQL("DELETE FROM trip WHERE id = " + id);
        try { d.execSQL("DELETE FROM road WHERE trip = " + id); } catch (RuntimeException e) { Log.w("Recorder", "no table for the roads", e); }
    }

    /** Where a drive is shown on the roads of the map. by = for each point how far it is moved, north and east, degrees x 1,000,000 (Follow.whole). maps = the maps this was found with (MapTiles.state), 0 if it is only what was known on the way */
    static final class Placed { long maps; int[] by; }
    /** Kept beside the points, which stay as they were measured. Nothing is kept for a drive that has been deleted meanwhile */
    void place(long id, long maps, int[] by) {
        ByteBuffer b = ByteBuffer.allocate(by.length * 2); for (int x : by) b.putShort((short) x);
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO road SELECT id, ?2, ?3 FROM trip WHERE id = ?1", new Object[] { id, maps, b.array() });
    }
    /** null if nothing is known */
    Placed placed(long id) {
        Cursor c;
        try { c = getReadableDatabase().rawQuery("SELECT maps, data FROM road WHERE trip = " + id, null); } catch (RuntimeException e) { return null; }
        try {
            if (!c.moveToFirst()) return null;
            Placed p = new Placed(); p.maps = c.getLong(0); ByteBuffer b = ByteBuffer.wrap(c.getBlob(1)); p.by = new int[b.remaining() / 2]; for (int i = 0; i < p.by.length; i++) p.by[i] = b.getShort();
            return p;
        } finally { c.close(); }
    }

    /** Newest first. For the list on the screen. */
    JSONArray list(int limit) throws JSONException {
        Cursor c = getReadableDatabase().rawQuery("SELECT * FROM trip ORDER BY id DESC LIMIT " + limit, null);
        try {
            JSONArray all = new JSONArray();
            while (c.moveToNext()) {
                JSONObject o = new JSONObject();
                for (int i = 0; i < c.getColumnCount(); i++) if (!c.isNull(i)) o.put(c.getColumnName(i), value(c, i));
                all.put(o);
            }
            return all;
        } finally { c.close(); }
    }

    /** Material for the efficiency trend: for each drive from since (ms) on, [number, start time, distance m, energy used Wh], on one line. */
    String usage(long since) {
        Cursor c = getReadableDatabase().rawQuery("SELECT id, start, distance, used FROM trip WHERE start >= " + since + " AND distance IS NOT NULL AND used IS NOT NULL ORDER BY start", null);
        try {
            StringBuilder s = new StringBuilder("[");
            while (c.moveToNext()) s.append(s.length() > 1 ? "," : "").append(c.getLong(0)).append(',').append(c.getLong(1)).append(',').append(Math.round(c.getDouble(2))).append(',').append(Math.round(c.getDouble(3)));
            return s.append("]").toString();
        } finally { c.close(); }
    }

    private static Object value(Cursor c, int i) {
        switch (c.getType(i)) {
            case Cursor.FIELD_TYPE_FLOAT: return Math.round(c.getDouble(i) * 1e6) / 1e6;
            case Cursor.FIELD_TYPE_STRING: return c.getString(i);
            default: return c.getLong(i);
        }
    }

    /** All points of a drive, one after the other (POINT) */
    int[] all(long id) {
        Cursor c = getReadableDatabase().rawQuery("SELECT data FROM chunk WHERE trip = " + id + " ORDER BY seq", null);
        try {
            int[] all = new int[64 * POINT]; int n = 0;
            while (c.moveToNext()) {
                ByteBuffer b = ByteBuffer.wrap(c.getBlob(0)); int more = b.remaining() / (POINT * 4) * POINT;
                if (n + more > all.length) all = Arrays.copyOf(all, 2 * (n + more));
                for (int i = 0; i < more; i++) all[n++] = b.getInt();
            }
            return Arrays.copyOf(all, n);
        } finally { c.close(); }
    }

    /** The route as one line [seconds, latitude e6, longitude e6, altitude dm, speed cm/s, seconds, ...]. A long one is thinned to about max points while keeping its shape (Thin). null where the altitude is unknown. */
    static String line(int[] all, int max) {
        int n = all.length / POINT; int[] lat = new int[n], lon = new int[n];
        for (int i = 0; i < n; i++) { lat[i] = all[i * POINT + 1]; lon[i] = all[i * POINT + 2]; }
        boolean[] keep = Thin.keep(lat, lon, n, max); StringBuilder s = new StringBuilder("[");
        for (int i = 0; i < n; i++) if (keep[i]) for (int k = 0; k < POINT; k++) { int v = all[i * POINT + k]; s.append(s.length() > 1 ? "," : "").append(k == 3 && v == NO_ALT ? "null" : String.valueOf(v)); }
        return s.append("]").toString();
    }

    /** Saves a GPX file for map apps in dir and returns the file name. With part, also writes one there without the surroundings of start and destination. */
    String gpx(long id, File dir, File part) throws IOException {
        Cursor c = getReadableDatabase().rawQuery("SELECT start FROM trip WHERE id = " + id, null);
        final long start;
        try { if (!c.moveToFirst()) return ""; start = c.getLong(0); } finally { c.close(); }
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no folder " + dir);
        String name = "drive-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date(start)) + ".gpx";
        int[] all = all(id);
        write(new File(dir, name), start, all, false);
        if (part != null) write(part, start, all, true);
        return name;
    }
    private static void write(File f, long start, int[] all, boolean hide) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            BufferedWriter w = new BufferedWriter(new OutputStreamWriter(out, "UTF-8"));
            Gpx.write(w, start, all, all.length, hide);
            w.flush();
            out.getFD().sync();
        }
    }
}
