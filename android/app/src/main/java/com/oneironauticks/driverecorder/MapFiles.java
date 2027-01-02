package com.oneironauticks.driverecorder;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Where the map files are: one per country, named <country>.map, in one of two folders. A new map goes to the storage chosen on the screen, or else to the one with more room.
 * big: /oem_data/<app ID>, a partition of 1 GiB that the stock software and NEMESIS share. Some cars may not let us use it.
 * home: maps/ in the app folder, on /data, 1 GiB that all apps share.
 * On a USB drive the maps are in the top folder or in a folder called map, as the build tool makes it. Their names do not matter.
 */
final class MapFiles {
    private static final String END = ".map", PART = ".part", USB = ".usb";
    /** Space left free: on /oem_data for the settings of the car and for NEMESIS, on /data for the other apps. The installer (post.sh) uses the same numbers. */
    static final long KEEP_BIG = 200L << 20, KEEP_HOME = 100L << 20;
    /** Where USB drives are mounted, and the large partition. Tests change these. */
    static String[] roots = { "/storage", "/mnt" };
    static File oem = new File("/oem_data");
    private final Context app; private final File home, big;
    /** The storage chosen for new maps, "" for the one with more room. once = only for the next map, chosen when the first choice was full. */
    volatile String into = "", once = "";
    MapFiles(Context c) { app = c; home = new File(c.getFilesDir(), "maps"); big = new File(oem, c.getPackageName()); }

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
    /** In which storage a new file of this map was begun: a copy, or else a download. "" if there is none. */
    String begun(String id, boolean copy) { for (File d : new File[] { big, home }) if (new File(d, id + (copy ? USB : PART)).length() > 0) return d.equals(big) ? BIG : HOME; return ""; }
    /** Deletes the map and everything unfinished. false if something is still there. */
    boolean delete(String id) { boolean ok = true; for (File f : all(id)) ok &= f.delete() || !f.exists(); return ok; }
    private File[] all(String id) { return new File[] { new File(big, id + END), new File(home, id + END), new File(big, id + PART), new File(home, id + PART), new File(big, id + USB), new File(home, id + USB) }; }

    /** One of the two storages as shown on the screen, in bytes: free, the whole size, what our maps take, and how much more they may take (below 0 if something already uses what should stay free). */
    static final class Storage {
        final String name; final long free, total, maps, spare;
        Storage(String name, long free, long total, long maps, long spare) { this.name = name; this.free = free; this.total = total; this.maps = maps; this.spare = spare; }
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
    /** The folder for new maps: the chosen one, or else the one that has more room left. A choice of /oem_data does not count in a car that does not let us use it. */
    private File aim() {
        String want = once.isEmpty() ? into : once; long b = spare(big);
        return want.equals(HOME) || b == Long.MIN_VALUE ? home : want.equals(BIG) || b > spare(home) ? big : home;
    }
    private File across(File dir) { return dir.equals(big) ? home : big; }
    /** The folder for a new file of this size. null if it does not fit there. */
    File room(long size) { File d = aim(); return fits(d, size) ? d : null; }
    /** The other storage, if a file of this size fits only there. Without a choice there is none: the one with more room was already tried. */
    String other(long size) { File d = across(aim()); return fits(d, size) ? d.equals(big) ? BIG : HOME : ""; }
    /** How many bytes have to be freed before a file of this size fits. */
    long lack(long size) { return lack(aim(), size); }
    long lack(File dir, long size) { return size - spare(dir); }
    /** The folder this map can be moved to. null if this car has only one. */
    File across(Region r) { File d = across(file(r).getParentFile()); return spare(d) == Long.MIN_VALUE ? null : d; }

    /** Turns a checked file into the map of this country. It stays in its folder, and an older map in the other folder is deleted. */
    void place(Region r, File fresh) throws IOException {
        File to = new File(fresh.getParentFile(), r.id + END);
        if (!fresh.renameTo(to)) throw new IOException("cannot replace");
        new File(across(to.getParentFile()), r.id + END).delete();
    }
    /** If the power went off inside place, both folders have a map of the same country: only the newer one stays. A copy that was cut off is deleted, unless it is so new that the installer may still be writing it. A map that was cut off is deleted too: it cannot be opened, and would keep a good one from being installed. */
    void tidy() {
        for (File d : new File[] { big, home }) for (String id : ids(d, USB)) { File f = new File(d, id + USB); if (System.currentTimeMillis() - f.lastModified() > 600000L) f.delete(); }
        for (File d : new File[] { big, home }) for (String id : ids(d)) { File f = new File(d, id + END); if (Region.broken(f)) f.delete(); }
        Set<String> twice = ids(big);
        twice.retainAll(ids(home));
        for (String id : twice) {
            File a = new File(big, id + END), b = new File(home, id + END);
            long[] x = Region.header(a), y = Region.header(b);
            (x == null || y != null && y[0] > x[0] ? a : b).delete();
        }
    }
    /** An empty place to copy to, in this folder or, if dir is null, in the folder for new maps. What an interrupted copy left behind is deleted first. null if there is no room. */
    File copyTo(Region r, long size, File dir) {
        String name = r.id + USB;
        new File(big, name).delete(); new File(home, name).delete();
        if (dir == null) dir = aim();
        return fits(dir, size) ? new File(dir, name) : null;
    }

    private static List<File> usbDirs() {
        List<File> l = new ArrayList<>();
        l.add(Environment.getExternalStorageDirectory());
        for (String root : roots) { l.add(new File(root)); File[] subs = new File(root).listFiles(); if (subs != null) for (File s : subs) { l.add(s); l.add(new File(s, "map")); } }
        return l;
    }
    /** A map file on a connected USB drive (or shared storage): which map it is (null: not on the list), date and size from its header (null: the file is cut off), and its real size. */
    static final class Found {
        final File file; final Region map; final long[] head; final long size;
        Found(File file, Region map, long[] head) { this.file = file; this.map = map; this.head = head; size = file.length(); }
    }
    /** The maps on the connected USB drives by id (those that are not on the list by path). Of the same map only the newest. Other files that end in .map are left out. */
    Map<String, Found> stick() {
        Map<String, Found> l = new LinkedHashMap<>();
        for (File d : usbDirs()) for (String name : ids(d)) {
            File f = new File(d, name + END);
            long[] head = Region.header(f);
            if (head == null && !Region.broken(f)) continue;
            Region r = Region.of(app, f);
            if (r == null) r = Region.byId(app, name);
            if (r == null && head == null) continue;
            String key = r == null ? f.getPath() : r.id;
            Found was = l.get(key);
            if (was == null || head != null && (was.head == null || head[0] > was.head[0])) l.put(key, new Found(f, r, head));
        }
        return l;
    }
    /** For the log: the connected USB drives, and whether we may read them. */
    static String drives() {
        StringBuilder b = new StringBuilder();
        for (File d : usbDirs()) if (d.getName().startsWith("usb") && d.isDirectory()) b.append(' ').append(d).append(d.list() == null ? " (not readable)" : "");
        return b.toString();
    }

    private static Set<String> ids(File d) { return ids(d, END); }
    private static Set<String> ids(File d, String end) {
        Set<String> s = new HashSet<>();
        String[] all = d.list();
        if (all != null) for (String n : all) if (n.endsWith(end) && new File(d, n).length() > 0) s.add(n.substring(0, n.length() - end.length()));
        return s;
    }
}
