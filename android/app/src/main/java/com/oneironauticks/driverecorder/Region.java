package com.oneironauticks.driverecorder;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

/** One map per country (large countries: per state or region). Kept in assets/map/regions.json and borders.bin. */
final class Region {
    final String id, path;
    private final String name, en;
    final int mb;
    private final int s, w, n, e;
    private int[][] rings;                       // rings of the border: latitude, longitude, latitude, longitude, ... (degrees x 1,000,000)

    private Region(JSONObject o) throws JSONException {
        id = o.getString("id"); name = o.getString("name"); en = o.getString("en"); path = o.getString("path"); mb = o.getInt("mb");
        JSONArray b = o.getJSONArray("box");
        s = b.getInt(0); w = b.getInt(1); n = b.getInt(2); e = b.getInt(3);
    }
    String name() { return Lang.ko() ? name : en; }
    /** middle of the map (degrees x 1,000,000) */
    int lat() { return (s + n) / 2; }
    int lon() { return (w + e) / 2; }
    /** Whether it is inside the border. */
    boolean has(double lat, double lon) {
        if (!box(lat, lon)) return false;
        boolean in = false;
        double y = lat * 1e6, x = lon * 1e6;
        for (int[] r : rings) for (int i = 0, j = r.length - 2; i < r.length; j = i, i += 2)
            if (r[i] > y != r[j] > y && x < (double) (r[j + 1] - r[i + 1]) * (y - r[i]) / ((double) r[j] - r[i]) + r[i + 1]) in = !in;
        return in;
    }
    /** Whether it is inside the rectangle covered by the map file. */
    boolean box(double lat, double lon) { return box(lat, lon, 0); }
    /** The same, or at most this far outside (degrees). */
    boolean box(double lat, double lon, double more) { return (lat + more) * 1e6 >= s && (lat - more) * 1e6 <= n && (lon + more) * 1e6 >= w && (lon - more) * 1e6 <= e; }

    private static List<Region> all;
    static synchronized List<Region> all(Context c) {
        if (all != null) return all;
        try (InputStream in = c.getAssets().open("map/regions.json"); InputStream lines = c.getAssets().open("map/borders.bin")) {
            JSONArray a = new JSONArray(new String(read(in), "UTF-8"));
            IntBuffer borders = ByteBuffer.wrap(read(lines)).asIntBuffer();       // about 150 thousand numbers: reading them one by one takes long in the car
            List<Region> list = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                Region r = new Region(a.getJSONObject(i));
                r.rings = new int[borders.get()][];
                for (int k = 0; k < r.rings.length; k++) borders.get(r.rings[k] = new int[borders.get() * 2]);
                list.add(r);
            }
            return all = list;
        } catch (IOException | JSONException x) { throw new RuntimeException(x); }
    }
    private static byte[] read(InputStream in) throws IOException { byte[] b = new byte[in.available()]; new DataInputStream(in).readFully(b); return b; }
    static Region byId(Context c, String id) { for (Region r : all(c)) if (r.id.equals(id)) return r; return null; }
    static List<Region> at(Context c, double lat, double lon) { List<Region> l = new ArrayList<>(); for (Region r : all(c)) if (r.has(lat, lon)) l.add(r); return l; }

    /** When several maps fit this place (they overlap a little at borders): the one a person chose, then one that is here, then the first on the list. null if there is none. */
    static Region choose(List<Region> here, String chosen, java.util.Collection<String> owned) {
        for (Region r : here) if (r.id.equals(chosen)) return r;
        for (Region r : here) if (owned.contains(r.id)) return r;
        return here.isEmpty() ? null : here.get(0);
    }

    /** Header of the map file: date made (ms) and file size. null if it is not a map. */
    static long[] header(InputStream in) throws IOException {
        DataInputStream d = new DataInputStream(in);
        byte[] magic = new byte[20];
        d.readFully(magic);
        if (!new String(magic, "US-ASCII").equals("mapsforge binary OSM")) return null;
        d.readInt(); d.readInt();
        long size = d.readLong(), date = d.readLong();
        return new long[] { date, size };
    }
    static long[] header(File f) {
        if (f.length() < 60) return null;
        try (InputStream in = new FileInputStream(f)) { long[] h = header(in); return h != null && h[1] == f.length() ? h : null; }
        catch (IOException x) { return null; }
    }
}
