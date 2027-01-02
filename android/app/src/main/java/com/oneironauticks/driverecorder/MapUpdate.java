package com.oneironauticks.driverecorder;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoWebExecutor;
import org.mozilla.geckoview.WebRequest;
import org.mozilla.geckoview.WebResponse;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.CRC32;

/**
 * Downloads the map of the country we are in, or maps a person chose from the list of all maps (queue), one after another and only over Wi-Fi. A person has to press the button.
 * Each time Wi-Fi connects, it checks whether the server has a new version of any map here (60 bytes per map). Installed versions are kept in MapLog.
 * Maps on a USB drive are copied without Wi-Fi, as many as the person ticked (bring).
 * Only one thing starts by itself: when there is no map of this place yet, the country is clear, and the Wi-Fi costs no data (first). A map a person deleted does not come back that way.
 *
 * GeckoWebExecutor does the network part. It shares only the name with Gecko: it turns on the encryption the server asks for (TLS 1.2 GCM) and downloads with the car's own networking.
 * If Wi-Fi drops it stops, and resumes when Wi-Fi is back. The map is swapped only after it is complete and has passed the check, so the map in use stays intact if the power goes off midway.
 */
public final class MapUpdate {
    public interface Listener { void onMap(String json); }

    static final String HOST = "download.mapsforge.org";
    private static final String TAG = "MapUpdate", BASE = "https://" + HOST + "/maps/v5/";
    private static final long HOUR = 3600000L, DAY = 24 * HOUR;
    /** for tests: pretend to be on Wi-Fi. null = the real state */
    static volatile Boolean fakeWifi;

    private static MapUpdate instance;
    public static synchronized MapUpdate get(Application app) { if (instance == null) instance = new MapUpdate(app); return instance; }

    private final Application app;
    private final MapTiles tiles;
    private final MapFiles files;
    private final MapLog log;
    private final SharedPreferences prefs;
    private final Handler h;
    private volatile Listener listener;
    private volatile boolean stop;
    private Thread worker;
    // state shown on the screen
    private Region region;                        // the map being handled. null = the country is unknown, or the map of this place is not on the list
    private Region local;                         // the map of this place. Differs from region only while the map of another country is being updated
    private boolean online, due;                  // Wi-Fi has just connected, so look for new versions
    private long tried;
    private String state = "idle";                // idle checking downloading waiting(Wi-Fi) paused verifying copying(from USB) moving(to the other storage) failed
    private String problem = "";
    private long total, done;
    private long lack;                            // with the problems "space" (a new map) and "full" (moving one): how many bytes have to be freed
    private String other = "";                    // with problem "space": the storage that was not chosen, if the map fits there
    private boolean copied;                       // the last map came from a USB drive, not from the server
    private boolean going;                        // the queue goes on by itself. Off after a stop, after a failure, and while the Wi-Fi may cost data after it had dropped
    private volatile Map<String, MapFiles.Found> stick = Collections.emptyMap();      // the maps on the USB drive when it was last looked at, by id
    private String drives = "";                   // what the log said last about it
    private final List<String> copies = new CopyOnWriteArrayList<>();                 // the maps to copy from it, in order, the one being copied included. Not remembered: the drive may be gone by then
    private volatile int brought;                 // how many of them have been copied
    private String slip = "";                     // why copying stopped: usb space
    private boolean broke;                        // a download was stopped to copy first, and goes on afterwards
    private Region dropped;                       // taken off the queue while it was being downloaded: what is here of it is deleted when the worker has stopped

    private MapUpdate(Application app) {
        this.app = app;
        tiles = MapTiles.get(app);
        files = new MapFiles(app);
        log = new MapLog(new File(files.home(), "versions.txt"));
        prefs = app.getSharedPreferences("map", Context.MODE_PRIVATE);
        files.into = prefs.getString("into", "");         // the installer (post.sh) reads it too
        HandlerThread t = new HandlerThread("map", Process.THREAD_PRIORITY_LESS_FAVORABLE);       // the screen waits for this: at BACKGROUND it hardly gets any CPU when the car is busy. Long work is done by map-work
        t.start();
        h = new Handler(t.getLooper());
        app.registerReceiver(new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { h.post(network); } }, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
        IntentFilter drive = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
        for (String a : new String[] { Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_EJECT, Intent.ACTION_MEDIA_REMOVED, Intent.ACTION_MEDIA_BAD_REMOVAL }) drive.addAction(a);
        drive.addDataScheme("file");
        app.registerReceiver(new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { h.post(new Runnable() { @Override public void run() { plugged(); tell(); } }); } }, drive);
        h.post(new Runnable() { @Override public void run() { files.tidy(); noteOwned(); going = queue().contains(prefs.getString("wanted", "")); pick(); } });
    }

    public void setListener(Listener l) { listener = l; h.removeCallbacks(look); if (l != null) h.post(look); }
    /** The position may come late or the car may cross a border, so look at the country again every 30 seconds while the screen is on. */
    private final Runnable look = new Runnable() { @Override public void run() { plugged(); pick(); network.run(); if (listener != null) h.postDelayed(this, Recorder.get(app).where() == null ? 5000 : 30000); } };

    // ---- called from the screen ----
    public void ask(final String what, final String arg) {
        h.post(new Runnable() { @Override public void run() {
            if (region == null && (what.equals("mapStart") || what.equals("mapPause") || what.equals("mapUsb"))) return;
            switch (what) {
                case "mapLook":                   // the free space or the USB drive may have changed. What is known about the last copying has been seen
                    plugged(); if (copies.isEmpty()) { brought = 0; slip = ""; }
                    if (problem.equals("full")) problem = "";
                    tell(); break;
                case "mapDelete": delete(arg.split(",")); break;
                case "mapCheck": check(false); break;
                case "mapStart": if (queue().contains(region.id)) going = true; want(true); start(); break;
                case "mapPause": copies.clear(); going = false; want(false); stop = true; if (worker == null) set("paused"); break;
                case "mapGets": {                 // maps chosen from the list. They wait if something is being done now
                    String half = prefs.getString("wanted", "");
                    if (!half.isEmpty()) line(half, true);          // a download that was cut off comes first
                    for (String id : arg.split(",")) line(id, true);
                    going = true; next(); tell(); break;
                }
                case "mapQueue": going = true; next(); tell(); break;                 // go on after a stop
                case "mapDrop": drop(arg); break;
                case "mapUsb": bring(region.id); break;
                case "mapCopies": bring(arg); break;                                  // maps chosen from those on the USB drive
                case "mapInto":                   // the storage for new maps, "" for the one with more room
                    files.into = arg; prefs.edit().putString("into", arg).commit();
                    if (worker == null && problem.equals("space")) problem = "";
                    tell(); break;
                case "mapOther":                  // the chosen storage is full: put this one map into the other
                    if (worker != null || region == null || !problem.equals("space") || other.isEmpty()) break;
                    files.once = other;
                    if (copied) bring(region.id); else { want(true); start(); }
                    if (worker == null) files.once = "";
                    break;
                case "mapMove": { Region r = Region.byId(app, arg); if (r != null) move(r); break; }
                case "mapRegion": if (worker == null && Region.byId(app, arg) != null) { prefs.edit().putString("region", arg).commit(); going = false; want(false); pick(); tell(); } break;
                case "mapGet": {                  // choose a country on the drive screen and download it at once
                    Region r = Region.byId(app, arg);
                    if (worker != null || r == null) break;
                    prefs.edit().putString("region", arg).commit(); pick();
                    aim(r); want(true); start();
                    break;
                }
                case "mapUpdate": {               // a new version for one of the maps here. It need not be the map of this place
                    Region r = Region.byId(app, arg);
                    if (worker == null && r != null && files.file(r).length() > 0) { aim(r); want(true); start(); }
                    break;
                }
                default: break;
            }
        } });
    }

    // ---- which country ----
    /** The maps for this place, by the position now or the last one from before the ignition was off. If there has never been a position: the map that is here, or those on a USB drive. With several here there is no telling which. */
    private List<Region> here() {
        double[] at = Recorder.get(app).kept();
        if (at != null) return Region.at(app, at[0], at[1]);
        List<Region> l = new ArrayList<>();
        Set<String> own = files.owned(), have = new HashSet<>(own);
        if (own.isEmpty()) for (MapFiles.Found f : stick.values()) if (f.map != null && f.head != null) have.add(f.map.id);
        if (own.size() < 2) for (Region r : Region.all(app)) if (have.contains(r.id)) l.add(r);
        return l;
    }
    /** The map that fits where we are. A chosen map that was interrupted is finished first, and so is an update of another country's map, unless there is no map of this place at all. */
    private void pick() {
        if (worker != null) return;
        Set<String> owned = files.owned();
        local = Region.choose(here(), prefs.getString("region", ""), prefs.getString("last", ""), owned);
        if (local != null && Recorder.get(app).kept() != null) prefs.edit().putString("last", local.id).commit();
        Region half = Region.byId(app, prefs.getString("wanted", ""));
        Region now = half != null && (queue().contains(half.id) || owned.contains(half.id) && (local == null || owned.contains(local.id))) ? half : local;
        if (now != region) aim(now);
    }

    // ---- maps chosen from the list ----
    /** Maps still to download, in order, the one being downloaded included. Remembered, so it goes on after the app was closed. */
    private List<String> queue() {
        List<String> l = new ArrayList<>();
        for (String id : prefs.getString("queue", "").split(",")) if (Region.byId(app, id) != null) l.add(id);
        return l;
    }
    /** Puts a map at the end of the queue, or takes it out. The download thread calls it too. */
    private synchronized void line(String id, boolean in) {
        List<String> l = queue();
        if (in ? l.contains(id) || !l.add(id) : !l.remove(id)) return;
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(s).append(',');
        prefs.edit().putString("queue", b.toString()).commit();
    }
    /** On to the first map to copy from the USB drive, or else the first of the queue. */
    private void next() {
        if (worker != null) return;
        if (!copies.isEmpty()) {
            MapFiles.Found f = stick.get(copies.get(0));
            if (f != null && f.head != null) { aim(f.map); copy(f); return; }
            copies.clear(); slip = "usb";                            // pulled out between two maps
        }
        List<String> l = queue();
        if (!going || l.isEmpty()) return;
        aim(Region.byId(app, l.get(0))); want(true); start();
    }
    /** Takes a map off the queue and deletes what is here of its download. A map that is already here stays. */
    private void drop(String id) {
        Region r = Region.byId(app, id);
        if (r == null || !queue().contains(id)) return;
        line(id, false);
        SharedPreferences.Editor e = prefs.edit().putBoolean("gone." + id, true);
        if (prefs.getString("wanted", "").equals(id)) e.putString("wanted", "");
        e.commit();
        if (region == r && worker != null) { stop = true; dropped = r; tell(); return; }
        files.part(r).delete();
        if (region == r) aim(r);
        pick(); next(); tell();
    }
    /** Deletes these maps and what is unfinished of them, except the one being worked on now. */
    private void delete(String[] ids) {
        boolean all = true;
        for (String id : ids) {
            boolean mine = region != null && region.id.equals(id);
            if (id.isEmpty() || mine && worker != null && !state.equals("checking")) continue;
            boolean had = files.owned().contains(id), ok = tiles.delete(id);
            line(id, false);
            Log.i(TAG, "deleted " + id + (ok ? "" : ", something is left")); all &= ok;
            SharedPreferences.Editor e = prefs.edit().putBoolean("gone." + id, true).remove("etag." + id).remove("safe." + id);
            if (prefs.getString("wanted", "").equals(id)) e.putString("wanted", "");
            e.commit();
            if (had) try { log.note(id, 0, 0, System.currentTimeMillis(), "deleted"); } catch (IOException x) { Log.w(TAG, "deletion not logged: " + x); }
            if (mine) { done = 0; if (worker == null) aim(region); }
        }
        pick();
        problem = all ? "" : "delete";
        tell();
    }
    private void aim(Region r) {
        region = r; state = "idle"; problem = ""; done = 0; total = 0;
        if (r == null) return;
        done = part().length(); total = prefs.getLong("latestSize." + r.id, 0);
        if (wanted()) state = "waiting"; else if (done > 0) state = "paused";
    }

    // ---- version: when the map was made, as written in the header of the map file ----
    /** Also records maps that did not come through the app (NEMESIS install). */
    private void noteOwned() {
        for (String id : files.owned()) {
            Region r = Region.byId(app, id);
            long[] own = r == null ? null : Region.header(files.file(r));
            if (own != null) note(r, own, files.file(r).lastModified(), "usb");
        }
    }
    private void note(Region r, long[] head, long at, String from) {
        try { log.note(r.id, head[0], head[1], at, from); } catch (IOException e) { Log.w(TAG, "version not logged: " + e); }
    }
    /** The version on the server. 0 if it has never been checked. */
    private long latest(Region r) { return prefs.getLong("latest." + r.id, 0); }
    private void learned(Region r, long[] head) { prefs.edit().putLong("latest." + r.id, head[0]).putLong("latestSize." + r.id, head[1]).putLong("checked." + r.id, System.currentTimeMillis()).commit(); }
    private boolean fresh(Region r, long[] own) { return latest(r) > 0 && (own == null || latest(r) > own[0]); }

    private File part() { return files.part(region); }

    /** Whether a download was requested and is not finished yet. Remembered per country, so it resumes after the app was closed. */
    private boolean wanted() { return region != null && prefs.getString("wanted", "").equals(region.id); }
    private void want(boolean on) { SharedPreferences.Editor e = prefs.edit().putString("wanted", on ? region.id : ""); if (on) e.remove("gone." + region.id); e.commit(); }

    // ---- Wi-Fi ----
    private boolean wifi() {
        if (fakeWifi != null) return fakeWifi;
        if (joined()) return true;
        NetworkInfo n = ((ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        return n != null && n.isConnected() && n.getType() == ConnectivityManager.TYPE_WIFI;
    }
    /**
     * Whether a separately installed USB Wi-Fi driver is connected as wlan1. The stock Wi-Fi is busy with the hotspot and does not know about this connection,
     * and ConnectivityManager answers that the car's modem is in use. When it disconnects, the driver removes the address.
     */
    private static boolean joined() {
        try {
            NetworkInterface n = NetworkInterface.getByName("wlan1");
            if (n == null || !n.isUp()) return false;
            for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address && !a.isAnyLocalAddress()) return true;
        } catch (SocketException e) { Log.w(TAG, "wlan1 not readable: " + e); }
        return false;
    }
    /** Whether this Wi-Fi may cost data (a phone hotspot). There is no way to know for wlan1, so assume it does. */
    private boolean metered() { return fakeWifi == null && (joined() || ((ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE)).isActiveNetworkMetered()); }

    private final Runnable network = new Runnable() {
        @Override public void run() {
            boolean on = wifi();
            if (on && !online) due = true;
            online = on;
            if (!on && state.equals("downloading")) stop = true;                                        // cut off. Copying from USB goes on
            else if (on && worker == null && state.equals("waiting") && wanted() && !metered() && Engine.runtime() != null) start();
            else if (on && worker == null && state.equals("waiting") && metered()) { problem = ""; going = false; set("paused"); }     // it does not resume by itself, so show the resume button
            else if (on && first()) { want(true); start(); }
            else if (on) autoCheck();
            tell();
        }
    };

    /** Whether it may download without asking. After a stop or a failure (state is not idle), wait for a person to press. */
    private boolean first() {
        double[] at = Recorder.get(app).where();
        return region != null && state.equals("idle") && region == local && files.file(region).length() == 0 && !prefs.getBoolean("gone." + region.id, false) && Engine.runtime() != null
                && at != null && region.has(at[0], at[1]) && here().size() == 1 && !metered();
    }

    /** For tests: look again right now. */
    void poke() { h.removeCallbacks(look); h.post(look); }

    // ---- is there a new map ----
    /** Each time Wi-Fi connects (at most once in 1 hour), and once a day while connected. Never downloads by itself. */
    private void autoCheck() {
        if (worker != null || Engine.runtime() == null) return;
        long now = System.currentTimeMillis(), since = Math.abs(now - prefs.getLong("checkedAt", 0));
        boolean time = since > (due ? HOUR : DAY) || (region != null && latest(region) == 0);
        if (!time) { due = false; return; }
        if (Math.abs(now - tried) < 10 * 60000L) return;              // do not keep asking a server that does not answer
        tried = now; due = false;
        check(true);
    }

    /** Every map here and the map of this place. quiet = it looked by itself, so a failure is not reported. */
    private void check(final boolean quiet) {
        if (worker != null) return;
        if (!wifi()) { problem = "wifi"; tell(); return; }
        final List<Region> all = new ArrayList<>();
        Set<String> ids = files.owned();
        for (Region r : new Region[] { region, local }) if (r != null) ids.add(r.id);
        for (String id : ids) { Region r = Region.byId(app, id); if (r != null) all.add(r); }
        if (all.isEmpty()) return;
        problem = "";
        set("checking");
        run(new Work() { @Override public String go() throws Exception {
            int ok = 0;
            Exception bad = null;
            for (Region r : all) {
                try {
                    WebResponse a = fetch(r, 0, 59, null);
                    long[] head = null;
                    try (InputStream in = a.body) { if (a.statusCode == 206) head = Region.header(in); }
                    if (head == null) throw new IOException("status " + a.statusCode);
                    learned(r, head);
                    ok++;
                } catch (Exception e) { bad = e; Log.w(TAG, "check failed: " + e); if (!wifi()) break; }
            }
            if (ok > 0) prefs.edit().putLong("checkedAt", System.currentTimeMillis()).commit();
            else if (!quiet) throw bad;
            return region != null && part().length() > 0 ? "paused" : "idle";
        } });
    }

    // ---- download ----
    private void start() {
        if (worker != null) return;
        if (!wifi()) { set("waiting"); return; }
        final Region r = region;
        problem = ""; copied = false;
        done = part().length();
        set("downloading");
        run(new Work() { @Override public String go() throws Exception {
            File part = files.part(r);
            long sure = prefs.getLong("safe." + r.id, Long.MAX_VALUE);
            if (part.length() > sure) { Log.i(TAG, "cut back from " + part.length() + " to " + sure); try (RandomAccessFile f = new RandomAccessFile(part, "rw")) { f.setLength(sure); } }       // the power went off: the end may never have reached the storage
            done = part.length();
            String tag = prefs.getString("etag." + r.id, "");
            WebResponse a = fetch(r, done, -1, done > 0 ? tag : null);
            boolean resumed = a.statusCode == 206 && done > 0;
            Log.i(TAG, "status " + a.statusCode + " from " + (resumed ? done : 0));
            if (a.statusCode != 200 && a.statusCode != 206) { if (a.statusCode == 416) part.delete(); throw new IOException("status " + a.statusCode); }
            if (!resumed) done = 0;                                  // from the start if the map on the server has changed
            long size = done + Long.parseLong(header(a, "Content-Length"));
            total = size;
            prefs.edit().putString("etag." + r.id, header(a, "ETag")).putLong("safe." + r.id, done).commit();
            if (resumed && !files.fits(part.getParentFile(), size - done)) {
                a.body.close();
                if (files.room(size) == null) return full(size, Math.min(files.lack(size), files.lack(part.getParentFile(), size - done)));
                part.delete(); done = 0;                             // this folder has filled up, but the other one has room for the whole map
                return go();
            }
            if (!resumed) {
                part.delete();
                File dir = files.room(size);
                if (dir == null) { a.body.close(); return full(size, files.lack(size)); }
                Log.i(TAG, "to " + dir + ", " + (dir.getUsableSpace() >> 20) + " MB free");
                part = new File(dir, part.getName());
            }
            a.setReadTimeoutMillis(30000);
            long told = 0, saved = done;
            IOException disk = null;
            try (InputStream in = a.body; FileOutputStream out = new FileOutputStream(part, resumed)) {
                byte[] b = new byte[1 << 16];
                try {
                    for (int n; (n = in.read(b)) >= 0; ) {
                        try {
                            out.write(b, 0, n);
                            done += n;
                            if (done - saved >= SAFE) { saved = done; safe(r, out); }
                        } catch (IOException e) { disk = e; break; }
                        if (stop || !wifi()) return wanted() ? "waiting" : "paused";
                        long now = System.currentTimeMillis();
                        if (now - told > 1000) { told = now; tell(); }
                    }
                } finally { try { safe(r, out); } catch (IOException e) { disk = e; } }      // the next try goes back to the last safe part
            }
            if (disk != null) {                                      // the car's storage did not take it
                long lack = files.lack(part.getParentFile(), size - done);
                if (lack > 0) return full(size, lack);
                throw disk;
            }
            if (part.length() < size) throw new IOException("short: " + part.length() + " of " + size);
            state = "verifying"; tell();
            if (Region.header(part) == null) { part.delete(); done = 0; throw new IOException("damaged"); }
            long[] head = Region.header(part);
            tiles.replace(r, part);
            learned(r, head); note(r, head, System.currentTimeMillis(), "wifi");
            want(false); line(r.id, false);
            prefs.edit().remove("safe." + r.id).commit();
            done = 0;
            return "idle";
        } });
    }

    private static final int SAFE = 16 << 20;
    /** Makes sure that what has been downloaded is on the storage, and remembers how much that is. */
    private void safe(Region r, FileOutputStream out) throws IOException { out.getFD().sync(); prefs.edit().putLong("safe." + r.id, done).commit(); }

    /** There is no room for a map of this size. */
    private String full(long size, long lack) { this.lack = lack; other = files.other(size); problem = "space"; return "failed"; }

    /** Copies a whole file and tells the screen how far it is. Returns the checksum of what was read. Copying from USB can be stopped. */
    private long write(File from, File to) throws IOException {
        long told = 0; CRC32 sum = new CRC32();
        try (InputStream in = new java.io.FileInputStream(from); FileOutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[1 << 18];
            for (int n; (n = in.read(b)) > 0; ) { if (stop && state.equals("copying")) throw new IOException("stopped"); out.write(b, 0, n); sum.update(b, 0, n); done += n; long now = System.currentTimeMillis(); if (now - told > 1000) { told = now; tell(); } }
            out.getFD().sync();
        }
        return sum.getValue();
    }
    private static long sum(File f) throws IOException {
        CRC32 sum = new CRC32(); byte[] b = new byte[1 << 18];
        try (InputStream in = new java.io.FileInputStream(f)) { for (int n; (n = in.read(b)) > 0; ) sum.update(b, 0, n); }
        return sum.getValue();
    }
    /** Moves a map to the other storage. The old file is deleted only after the copy has been read back and is the same. */
    private void move(final Region r) {
        final File from = files.file(r), dir = files.across(r);
        if (worker != null || from.length() == 0 || dir == null) return;
        if (!files.fits(dir, from.length())) { lack = files.lack(dir, from.length()); problem = "full"; tell(); return; }
        aim(r);
        problem = ""; done = 0; total = from.length();
        set("moving");
        run(new Work() { @Override public String go() throws Exception {
            File to = files.copyTo(r, from.length(), dir);
            if (to == null) { lack = files.lack(dir, from.length()); problem = "full"; return "failed"; }
            try {
                long read = write(from, to);
                tell();                                              // everything is copied, now it is compared
                if (to.length() != from.length() || sum(to) != read) throw new IOException("the copy differs");
                tiles.replace(r, to);
            } catch (IOException e) { to.delete(); lack = files.lack(dir, from.length()); problem = lack > 0 ? "full" : "move"; throw e; }      // full: something else has taken the space meanwhile
            Log.i(TAG, "moved " + r.id + " to " + dir);
            return "moved";
        } });
    }

    // ---- copying from a USB drive ----
    /** Looks at what is on the drive. Android says when one comes or goes, and the screen looks by itself now and then. */
    private void plugged() {
        stick = files.stick();
        if (stick.isEmpty()) brought = 0;
        StringBuilder b = new StringBuilder(MapFiles.drives()).append(", maps:");
        for (MapFiles.Found f : stick.values()) b.append(' ').append(f.map == null ? "?" : f.map.id).append(f.head == null ? " (cut off)" : "");
        String now = b.toString();
        if (!now.equals(drives)) { drives = now; Log.i(TAG, "usb" + now); }
    }
    /** Copies these maps, one after another. A download waits for them, because the drive may be pulled out soon. */
    private void bring(String ids) {
        brought = 0; slip = "";
        for (String id : ids.split(",")) { MapFiles.Found f = stick.get(id); if (f != null && f.map != null && f.head != null && !copies.contains(id)) copies.add(id); }
        if (!copies.isEmpty() && state.equals("downloading")) broke = stop = true; else next();
        tell();
    }
    /** Back to the download that was stopped for the copies. */
    private void back() { broke = false; if (wanted()) start(); }
    private void copy(MapFiles.Found f) {
        final Region r = f.map; final File from = f.file; final long size = f.size;
        copied = true; done = 0; total = size;
        set("copying");
        run(new Work() { @Override public String go() throws Exception {
            File to = files.copyTo(r, size, null);
            if (to == null) return full(size, files.lack(size));
            long[] head;
            try {
                write(from, to);
                head = Region.header(to);
                if (head == null) throw new IOException("damaged");
                tiles.replace(r, to);
            } catch (IOException e) {
                to.delete();
                if (stop) { done = 0; total = 0; return "idle"; }
                long lack = files.lack(to.getParentFile(), size);
                if (lack > 0) return full(size, lack);
                problem = "usb"; throw e;
            }
            prefs.edit().remove("gone." + r.id).commit();
            note(r, head, System.currentTimeMillis(), "usb");
            if (wanted()) want(false);
            line(r.id, false); copies.remove(r.id); brought++;
            if (!fresh(r, head)) files.part(r).delete();             // the rest of a download is not needed any more
            done = 0; total = 0;
            return "idle";
        } });
    }

    private interface Work { String go() throws Exception; }
    private void run(final Work w) {
        stop = false;
        worker = new Thread("map-work") { @Override public void run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            String next;
            try { next = w.go(); }
            catch (Exception e) {
                Log.w(TAG, "failed: " + e);
                next = !state.equals("copying") && problem.isEmpty() && wanted() && (!wifi() || stop && state.equals("downloading")) ? "waiting" : "failed";      // stop: the Wi-Fi was away for a moment and may be back already
                if (next.equals("failed") && problem.isEmpty()) problem = "network";
            }
            final String end = next;
            h.post(new Runnable() { @Override public void run() {
                worker = null; files.once = "";
                boolean off = dropped != null, moved = end.equals("moved"), copy = state.equals("copying"), bad = end.equals("failed");
                if (off) { files.part(dropped).delete(); dropped = null; }
                if (bad && copy) { slip = problem; copies.clear(); } else if (bad) going = false;
                if (moved || off) aim(region); else set(end);
                if (moved || off || copy || end.equals("idle")) pick();      // back to the map of this place, or to a download that was cut off
                if (broke && copies.isEmpty()) back();
                if (copy || !copies.isEmpty() || !bad && !end.equals("waiting")) next();
                if (moved || state.equals("waiting")) network.run(); else tell();
            } });
        } };
        worker.start();
    }

    /** From from to to (to the end if to < 0). With a tag, the server resumes only if its file has not changed. */
    private WebResponse fetch(Region r, long from, long to, String tag) throws Exception {
        GeckoRuntime rt = Engine.runtime();
        if (rt == null) throw new IOException("engine not started");
        WebRequest.Builder b = new WebRequest.Builder(BASE + r.path).header("Accept-Encoding", "identity").cacheMode(WebRequest.CACHE_MODE_NO_STORE);
        if (to >= 0 || from > 0) b.header("Range", "bytes=" + from + "-" + (to >= 0 ? String.valueOf(to) : ""));
        if (tag != null && !tag.isEmpty()) b.header("If-Range", tag);
        try { return new GeckoWebExecutor(rt).fetch(b.build(), GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).poll(30000); }
        catch (Exception e) { throw e; }
        catch (Throwable t) { throw new IOException(t); }
    }
    private static String header(WebResponse r, String name) throws IOException {
        for (Map.Entry<String, String> e : r.headers.entrySet()) if (e.getKey().equalsIgnoreCase(name)) return e.getValue();
        throw new IOException("no " + name);
    }

    // ---- to the screen ----
    /** Versions of one map: the one here (date), the one on the server (newDate), the install record (at, from, prev = the version before). */
    private JSONObject version(JSONObject o, Region r, long[] own) throws JSONException {
        o.put("id", r.id).put("name", r.name());
        if (own != null) {
            o.put("date", own[0]).put("size", own[1]);
            List<MapLog.Entry> past = log.of(r.id);
            if (!past.isEmpty()) { MapLog.Entry e = past.get(past.size() - 1); o.put("at", e.at).put("from", e.from); }
            if (past.size() > 1) o.put("prev", past.get(past.size() - 2).date);
        }
        if (latest(r) > 0) o.put("newDate", latest(r)).put("checked", prefs.getLong("checked." + r.id, 0)).put("fresh", fresh(r, own));
        long size = prefs.getLong("latestSize." + r.id, 0);
        return o.put("mb", size > 0 ? Math.round(size / 1e6) : r.mb);
    }
    private void set(String s) { state = s; Log.i(TAG, s + " " + problem + " " + done); tell(); }
    /** The maps to copy, the queue, then everything else that takes up space: every map with its version, what deleting it frees (bytes), where it is, where a new file of it was begun (to), the unfinished part, its place among those to copy and in the queue from 1 (copy, next), and whether we are inside it (near). */
    private JSONArray held(List<Region> near) throws JSONException {
        JSONArray l = new JSONArray(); List<String> next = queue();
        Set<String> all = new LinkedHashSet<>(copies); all.addAll(next); all.addAll(files.kept());
        for (String id : all) {
            Region r = Region.byId(app, id);
            JSONObject o = r != null ? version(new JSONObject(), r, Region.header(files.file(r))).put("part", files.part(r).length()) : new JSONObject().put("id", id).put("name", id);      // a map that is no longer on the list can still be deleted
            MapFiles.Found f = copies.contains(id) ? stick.get(id) : null;
            if (f != null) o.put("mb", Math.round(f.size / 1e6));
            l.put(o.put("bytes", files.bytes(id)).put("in", files.storage(id)).put("to", files.begun(id, r == region && (state.equals("copying") || state.equals("moving")))).put("copy", copies.indexOf(id) + 1).put("next", next.indexOf(id) + 1).put("near", near.contains(r)));
        }
        return l;
    }
    /** The maps on the USB drive. why = why one cannot be copied: "have" this version or a newer one is here, "cut" the file is not complete, "list" there is no such map on the list. "" = it can. */
    private JSONArray stick() throws JSONException {
        JSONArray l = new JSONArray();
        for (MapFiles.Found f : stick.values()) {
            long[] own = f.map == null ? null : Region.header(files.file(f.map));
            l.put(new JSONObject().put("id", f.map == null ? "" : f.map.id).put("name", f.map == null ? f.file.getName() : f.map.name()).put("size", f.size).put("date", f.head == null ? 0 : f.head[0])
                    .put("why", f.map == null ? "list" : f.head == null ? "cut" : own != null && own[0] >= f.head[0] ? "have" : ""));
        }
        return l;
    }
    private JSONArray storages() throws JSONException {
        JSONArray l = new JSONArray();
        for (MapFiles.Storage s : files.storages()) l.put(new JSONObject().put("name", s.name).put("free", s.free).put("total", s.total).put("maps", s.maps).put("spare", s.spare));
        return l;
    }
    private void tell() {
        Listener l = listener;
        if (l == null) return;
        try {
            double[] at = Recorder.get(app).kept();
            List<Region> here = here(), near = at == null ? new ArrayList<Region>() : here;
            JSONArray places = new JSONArray(), choices = new JSONArray();
            for (Region r : near) places.put(r.id);
            JSONArray held = held(near), rooms = storages(); long done = this.done;          // read together: the screen adds what is still to come to what is there
            // near: the maps of the place we are at, also while another map is being worked on
            JSONObject o = new JSONObject().put("near", places).put("held", held).put("storages", rooms).put("stick", stick()).put("brought", brought).put("slip", slip).put("into", files.into).put("going", going).put("wifi", wifi()).put("metered", metered()).put("choices", choices);
            if (at != null) o.put("spot", new JSONArray().put(at[0]).put(at[1]));
            if (region == null) {
                l.onMap(o.put("id", "").put("name", "").put("mb", 0).put("state", "idle").put("problem", at == null ? "" : "place").put("usb", false).put("done", 0).put("total", 0).toString());
                return;
            }
            long[] own = Region.header(files.file(region));
            if (region == local) for (Region r : here) choices.put(new JSONObject().put("id", r.id).put("name", r.name()).put("mb", r.mb));
            MapFiles.Found f = stick.get(region.id); long[] usb = f == null ? null : f.head;
            version(o, region, own).put("away", region != local).put("lat", region.lat()).put("lon", region.lon()).put("state", state).put("problem", problem)
                    .put("usb", usb != null && (own == null || usb[0] > own[0])).put("done", done).put("total", total).put("lack", lack).put("other", problem.equals("space") ? other : "");
            l.onMap(o.toString());
        } catch (JSONException e) { throw new RuntimeException(e); }
    }
}
