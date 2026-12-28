package com.oneironauticks.driverecorder;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Where the map files are: one per country, maps/<country>.map in the app folder. On a USB drive, <country>.map in the top folder. */
final class MapFiles {
    private static final String END = ".map";
    /** Where USB drives are mounted. Tests change this. */
    static String[] roots = { "/storage", "/mnt" };
    private final File dir;
    MapFiles(Context c) { dir = new File(c.getFilesDir(), "maps"); }

    File dir() { dir.mkdirs(); return dir; }
    File file(Region r) { return new File(dir, r.id + END); }
    /** The countries whose maps are here. */
    Set<String> owned() { return ids(dir); }

    private static List<File> usbDirs() {
        List<File> l = new ArrayList<>();
        l.add(Environment.getExternalStorageDirectory());
        for (String root : roots) { l.add(new File(root)); File[] subs = new File(root).listFiles(); if (subs != null) for (File s : subs) l.add(s); }
        return l;
    }
    /** A complete map of this country on a connected USB drive (or shared storage). null if there is none. */
    File usb(Region r) { for (File d : usbDirs()) { File f = new File(d, r.id + END); if (Region.header(f) != null) return f; } return null; }
    Set<String> onUsb() { Set<String> s = new HashSet<>(); for (File d : usbDirs()) s.addAll(ids(d)); return s; }

    private static Set<String> ids(File d) {
        Set<String> s = new HashSet<>();
        String[] all = d.list();
        if (all != null) for (String n : all) if (n.endsWith(END) && new File(d, n).length() > 0) s.add(n.substring(0, n.length() - END.length()));
        return s;
    }
}
