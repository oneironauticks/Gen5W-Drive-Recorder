package com.oneironauticks.driverecorder;

import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Record of map versions: when, which version, and where it came from. A text file that only grows (maps/versions.txt).
 * One line = country, version (when the map was made, ms), size, when it was installed (ms), source (wifi, usb). Version and size 0 = it was deleted then. The version is read from the header of the map file, so swapping the file does not fool it.
 */
final class MapLog {
    static final class Entry {
        final String id, from; final long date, size, at;
        Entry(String id, long date, long size, long at, String from) { this.id = id; this.date = date; this.size = size; this.at = at; this.from = from; }
    }
    private final File file;
    private final List<Entry> all = new ArrayList<>();

    MapLog(File file) {
        this.file = file;
        if (!file.exists()) return;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"))) {
            for (String s; (s = in.readLine()) != null; ) {
                String[] p = s.split("\t");
                try { all.add(new Entry(p[0], Long.parseLong(p[1]), Long.parseLong(p[2]), Long.parseLong(p[3]), p[4])); } catch (RuntimeException cut) { }      // a line cut off by a power loss
            }
        } catch (IOException e) { Log.w("MapUpdate", "versions not read: " + e); }        // the maps work without it
    }

    /** Versions installed for this country since it was last deleted, oldest first. */
    synchronized List<Entry> of(String id) { List<Entry> l = new ArrayList<>(); for (Entry e : all) if (e.id.equals(id)) { if (e.size == 0) l.clear(); else l.add(e); } return l; }

    /** Writes one line if the version here differs from the last record. */
    synchronized void note(String id, long date, long size, long at, String from) throws IOException {
        List<Entry> l = of(id);
        Entry last = l.isEmpty() ? null : l.get(l.size() - 1);
        if (last != null && last.date == date && last.size == size) return;
        all.add(new Entry(id, date, size, at, from));
        try (FileOutputStream out = new FileOutputStream(file, true)) { out.write(("\n" + id + "\t" + date + "\t" + size + "\t" + at + "\t" + from).getBytes("UTF-8")); out.getFD().sync(); }      // line break first: the new line stays whole even if the one before was cut off
    }
}
