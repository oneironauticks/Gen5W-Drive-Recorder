package com.oneironauticks.driverecorder;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Where the map files are: one per country, named <country>.map, in one of two folders. A new map goes to the one with more room.
 * big: /oem_data/<app ID>, a partition of 1 GiB that the stock software and NEMESIS share. Some cars may not let us use it.
 * home: maps/ in the app folder, on /data, 1 GiB that all apps share.
 * On a USB drive, <country>.map is in the top folder.
 */
final class MapFiles {
    private static final String END = ".map", PART = ".part", USB = ".usb";
    /** Space left free: on /oem_data for the settings of the car and for NEMESIS, on /data for the other apps. The installer (post.sh) uses the same numbers. */
    static final long KEEP_BIG = 200L << 20, KEEP_HOME = 100L << 20;
    /** Where USB drives are mounted, and the large partition. Tests change these. */
    static String[] roots = { "/storage", "/mnt" };
    static File oem = new File("/oem_data");
    private final File home, big;
    MapFiles(Context c) { home = new File(c.getFilesDir(), "maps"); big = new File(oem, c.getPackageName()); }

    File home() { home.mkdirs(); return home; }
    /** The map of this country, or the place where it would be. */
    File file(Region r) { return find(r.id + END); }
    /** Its unfinished download, or the place where it would be. */
    File part(Region r) { return find(r.id + PART); }
    private File find(String name) { File f = new File(big, name); return f.length() > 0 ? f : new File(home, name); }
    /** The countries whose maps are here. */
    Set<String> owned() { Set<String> s = ids(big); s.addAll(ids(home)); return s; }

    /** Every id that takes up space here: a map, an unfinished download, or a copy that was cut off. */
    Set<String> kept() { Set<String> s = new TreeSet<>(); for (File d : new File[] { big, home }) for (String end : new String[] { END, PART, USB }) s.addAll(ids(d, end)); return s; }
    /** How many bytes deleting it would free. */
    long bytes(String id) { long n = 0; for (File f : all(id)) n += f.length(); return n; }
    /** Which storage the map is in, or else what is left of a download. */
    String storage(String id) { for (File f : all(id)) if (f.length() > 0) return f.getParentFile().equals(big) ? BIG : HOME; return HOME; }
    /** Deletes the map and everything unfinished. false if something is still there. */
    boolean delete(String id) { boolean ok = true; for (File f : all(id)) ok &= f.delete() || !f.exists(); return ok; }
    private File[] all(String id) { return new File[] { new File(big, id + END), new File(home, id + END), new File(big, id + PART), new File(home, id + PART), new File(big, id + USB), new File(home, id + USB) }; }

    /** One of the two storages as shown on the screen, in bytes: free, the whole size, what our maps take, and how much more they may take. */
    static final class Storage {
        final String name; final long free, total, maps, spare;
        Storage(String name, long free, long total, long maps, long spare) { this.name = name; this.free = free; this.total = total; this.maps = maps; this.spare = Math.max(0, spare); }
    }
    private static final String BIG = "/oem_data", HOME = "/data";
    /** Both storages. Only /data if this car does not let us use the other one. */
    List<Storage> storages() {
        List<Storage> l = new ArrayList<>();
        for (File d : new File[] { home, big }) {
            long spare = spare(d), maps = 0;
            if (spare == Long.MIN_VALUE) continue;
            File[] in = d.listFiles();
            if (in != null) for (File f : in) maps += f.length();
            l.add(new Storage(d.equals(big) ? BIG : HOME, free(d), d.getTotalSpace(), maps, spare));
        }
        return l;
    }

    private static long free(File dir) { return dir.getUsableSpace(); }
    /** How many bytes of maps this folder can still take. */
    private long spare(File dir) {
        if (!dir.equals(big)) return free(home()) - KEEP_HOME;
        return (big.isDirectory() || big.mkdir()) && big.canWrite() ? free(big) - KEEP_BIG : Long.MIN_VALUE;
    }
    boolean fits(File dir, long size) { return spare(dir) >= size; }
    /** The folder for a new file of this size: the one that has more room left. null if it does not fit there, and so not in the other one either. */
    File room(long size) { File more = spare(big) > spare(home) ? big : home; return fits(more, size) ? more : null; }
    /** How many bytes have to be freed before a file of this size fits. */
    long lack(long size) { return size - Math.max(spare(big), spare(home)); }

    /** Turns a checked file into the map of this country. It stays in its folder, and an older map in the other folder is deleted. */
    void place(Region r, File fresh) throws IOException {
        File to = new File(fresh.getParentFile(), r.id + END);
        if (!fresh.renameTo(to)) throw new IOException("cannot replace");
        new File(to.getParentFile().equals(big) ? home : big, r.id + END).delete();
    }
    /** If the power went off inside place, both folders have a map of the same country: only the newer one stays. */
    void tidy() {
        Set<String> twice = ids(big);
        twice.retainAll(ids(home));
        for (String id : twice) {
            File a = new File(big, id + END), b = new File(home, id + END);
            long[] x = Region.header(a), y = Region.header(b);
            (x == null || y != null && y[0] > x[0] ? a : b).delete();
        }
    }
    /** An empty place to copy to from a USB drive. What an interrupted copy left behind is deleted first. null if there is no room. */
    File copyTo(Region r, long size) {
        String name = r.id + USB;
        new File(big, name).delete(); new File(home, name).delete();
        File dir = room(size);
        return dir == null ? null : new File(dir, name);
    }

    private static List<File> usbDirs() {
        List<File> l = new ArrayList<>();
        l.add(Environment.getExternalStorageDirectory());
        for (String root : roots) { l.add(new File(root)); File[] subs = new File(root).listFiles(); if (subs != null) for (File s : subs) l.add(s); }
        return l;
    }
    /** A complete map of this country on a connected USB drive (or shared storage). null if there is none. */
    File usb(Region r) { for (File d : usbDirs()) { File f = new File(d, r.id + END); if (Region.header(f) != null) return f; } return null; }
    Set<String> onUsb() { Set<String> s = new HashSet<>(); for (File d : usbDirs()) s.addAll(ids(d)); return s; }

    private static Set<String> ids(File d) { return ids(d, END); }
    private static Set<String> ids(File d, String end) {
        Set<String> s = new HashSet<>();
        String[] all = d.list();
        if (all != null) for (String n : all) if (n.endsWith(end) && new File(d, n).length() > 0) s.add(n.substring(0, n.length() - end.length()));
        return s;
    }
}
