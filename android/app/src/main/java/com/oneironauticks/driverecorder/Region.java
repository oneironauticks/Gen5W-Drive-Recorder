package com.oneironauticks.driverecorder;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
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
    /** The maps that contain this place. Where maps leave a gap (San Marino, a few strips of coast), the nearest one, if its border is less than GAP away. */
    static List<Region> at(Context c, double lat, double lon) {
        List<Region> l = new ArrayList<>();
        for (Region r : all(c)) if (r.has(lat, lon)) l.add(r);
        if (!l.isEmpty()) return l;
        Region near = null;
        double best = GAP;
        for (Region r : all(c)) { double d = r.away(lat, lon); if (d < best) { best = d; near = r; } }
        if (near != null) l.add(near);
        return l;
    }
    private static final double GAP = .2;                     // degrees of latitude, about 22 km
    /** One degree of longitude, measured in degrees of latitude. */
    private static double thin(double lat) { return Math.max(.05, Math.cos(Math.toRadians(lat))); }
    /** How far the border is from a place outside, in degrees of latitude. Infinite if it is farther than GAP. */
    private double away(double lat, double lon) {
        double thin = thin(lat), best = Double.POSITIVE_INFINITY;
        if (!box(lat, lon, GAP / thin)) return best;
        for (int[] r : rings) for (int i = 0, j = r.length - 2; i < r.length; j = i, i += 2) {
            double y = r[j] - lat * 1e6, x = (r[j + 1] - lon * 1e6) * thin, dy = r[i] - r[j], dx = (r[i + 1] - r[j + 1]) * thin, len = dy * dy + dx * dx;
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, -(y * dy + x * dx) / len));             // the closest point on this side of the border
            best = Math.min(best, Math.hypot(y + t * dy, x + t * dx));
        }
        return best / 1e6;
    }
    /** For sorting by distance: how far the rectangle of the map is, and among those equally far, its middle. */
    double far(double lat, double lon) {
        double y = lat * 1e6, x = lon * 1e6, thin = thin(lat);
        return Math.hypot(Math.max(0, Math.max(s - y, y - n)), Math.max(0, Math.max(w - x, x - e)) * thin) + Math.hypot(lat() - y, (lon() - x) * thin) / 1000;
    }

    /** When several maps fit this place (they overlap a little at borders): the one a person chose, then one that is here, then the one we were in until now. null if there is none. */
    static Region choose(List<Region> here, String chosen, String last, java.util.Collection<String> owned) {
        Region best = null;
        int most = -1;
        for (Region r : here) {
            int n = (r.id.equals(chosen) ? 4 : 0) + (owned.contains(r.id) ? 2 : 0) + (r.id.equals(last) ? 1 : 0);
            if (n > most) { most = n; best = r; }
        }
        return best;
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
    /** Is this file a map that was cut off, by a power cut for example? false if it cannot be read just now, or is something else. */
    static boolean broken(File f) {
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            byte[] all = new byte[60]; in.readFully(all);
            if (Arrays.equals(Arrays.copyOf(all, 20), new byte[20])) return true;           // empty: only the length was written
            long[] h = header(new ByteArrayInputStream(all));
            return h != null && h[1] != f.length();
        } catch (EOFException x) { return true; } catch (IOException x) { return false; }
    }
    /** Which map this file is, by the area written in its header: a copy called "south-korea (1).map" is found too. null if the list has no map of that area. */
    static Region of(Context c, File f) {
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            in.readFully(new byte[44]);
            int s = in.readInt(), w = in.readInt(), n = in.readInt(), e = in.readInt();
            for (Region r : all(c)) if (close(r.s, s) && close(r.w, w) && close(r.n, n) && close(r.e, e)) return r;
        } catch (IOException x) { return null; }
        return null;
    }
    /** Within 0.2 degrees. The two most similar areas on the list differ by 0.45. */
    private static boolean close(int a, int b) { return Math.abs((long) a - b) < 200000; }
    static long[] header(File f) {
        if (f.length() < 60) return null;
        try (InputStream in = new FileInputStream(f)) { long[] h = header(in); return h != null && h[1] == f.length() ? h : null; }
        catch (IOException x) { return null; }
    }
}
