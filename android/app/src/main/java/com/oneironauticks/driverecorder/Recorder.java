package com.oneironauticks.driverecorder;

import android.Manifest;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.GpsStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The drive recorder. Runs inside RecorderService, whatever the screen does. All work is done on the single thread "rec".
 *
 * Automatic: starts when the gear leaves P, ends when the ignition goes off.
 * Driving time counts only while the gear is R, N or D (Gear). If the gear cannot be read, or reads P while driving, movement starts the recording (5 km/h for 2 seconds) and time keeps counting.
 * Efficiency is distance / energy used, counted like the instrument cluster does (EnergyMeter): from what leaves the battery (Battery), and from the car's counters where that is not heard. The cluster sends its own final number at the next ignition, and the finished drive takes it over (ask). Altitude follows the number of the stock navigation, and GPS if there is none (Height).
 * That is with "Include idling" on (idling), as it is until a person turns it off: however long the car stands in P, the drive goes on, and all the energy counts from the moment the ignition came on (came).
 * With it off, what was used in P does not count, and a drive ends after 10 minutes in P. If the car is turned on again within 10 minutes, the recording continues.
 * When GPS is lost (tunnel), the route continues with the position worked out by the car or with the cluster speed; when GPS is back it is corrected and learned from (Tunnel).
 * On the screen the route and the car are on the roads of the map (OnRoad), and a finished drive is looked at again as a whole (match). What is recorded stays as it was measured.
 * What the instrument cluster is told about the route, the speed limit and the camera ahead goes on to the screen, recording or not (ClusterLog).
 * Coordinates and road names are never logged.
 */
public final class Recorder implements LocationListener {
    public interface Listener { void onDrive(String type, String json); }

    private static final String TAG = "Recorder";
    private static final double GO = 5 / 3.6;
    private static final long PARKED_MS = 10 * 60000L, HOLD_MS = 60000L, ENERGY_MS = 5000, PARK_SAVE_MS = 30000;
    private static final long REST_MS = 60000, JUST_ON_MS = 180000;       // how often the energy values before departure are kept / a service started this soon after power-on counts as there since ignition
    private static final long REBOOT_MS = 5 * 60000;   // what was noted in this ignition still counts after the app or the head unit was down, if that took no longer than this
    private static final String NAVI = "com.hkmc.telematics.gis.action.NAVI_GPS_CHANGED", NAVI_ALT = "com.hkmc.telematics.gis.extra.ALT";
    private static final double COMPARE = 5000;        // m. How often the numbers so far are written to the log
    private static final double TOO_SHORT = 300;       // m. A recording that started and ended by itself is not kept if it is shorter than this (moving the car in a parking lot). One started or ended by hand is kept even if it is short or the car only stood still
    private static final int CHUNK = 10;
    /** EnergyMeter.by and the column "method" of a drive that lasts until the ignition goes off (idling) */
    static final String IDLE = "idle";
    /** The same column once the cluster has given such a drive its efficiency (Store.confirm) */
    static final String CAR = "car";
    private static final long CLOCK_MS = 2000;         // if the difference is this large, the car's clock was set
    private static final long GONE_MS = 1500, STEP_MS = 200;       // without GPS for this long, continue with the car's speed / how often to do so
    private static final long SHOW_MS = 400;           // how often the numbers on the screen are read. The power tab of the stock split screen reads every 1 second, and the car's values change every 0.2 to 1 second (car log)

    private static Recorder instance;
    public static synchronized Recorder get(Context c) {
        if (instance == null) instance = new Recorder(c.getApplicationContext());
        return instance;
    }

    private final Context app;
    private final Handler rec, nets, ways;   // the recorder itself / reads the roads around the car / puts whole drives on their roads
    private final Store store;
    private final SharedPreferences prefs;
    private final Vehicle vehicle;
    private final Battery battery;
    private volatile Listener listener;
    private boolean started;

    private TripMeter meter;                 // null = not recording
    private EnergyMeter energy = new EnergyMeter();
    private String own;                      // how EnergyMeter worked out the energy used. null = not read yet since power-on
    private final EnergyMeter.Loss loss = new EnergyMeter.Loss();      // learned from the cluster and saved ("share")
    private int output, average;             // the car's total output and average efficiency last written to the log
    private double risen;                    // distance at which the altitudes were last written to the log
    private Gear time = new Gear(0);
    private long id, startMs, lastMs, activeMs, fixAt;      // activeMs = when the car was last in use
    private long clockBase;                  // the car's clock - time since boot. 0 = not yet
    private int gear = Gear.UNKNOWN;
    private boolean gearKnown;               // the gear could be read in this drive
    private boolean wrongP;                  // it read P while driving: treat the gear as unreadable until something other than P comes
    private long clockAt, energyAt;          // time since boot (ms). 0 = not yet
    private boolean hold;                    // ended by hand: does not start automatically until the car has stopped once
    private long stillMs;
    private boolean byHand;                  // this recording was started or ended by hand. The number is saved ("hand") so that it is known after the ignition was off
    private final TripMeter idle = new TripMeter();
    private final ArrayDeque<TripMeter.Fix> before = new ArrayDeque<>();   // the few seconds before the departure was noticed
    private final ArrayDeque<Long> beforeMs = new ArrayDeque<>();
    private int[] points = new int[CHUNK * Store.POINT];
    private int count;
    private static final int MOST = 400000;  // numbers kept in memory while the storage is full: 80,000 points, more than 600 km
    private boolean full;                    // the last write failed, most likely because the storage is full
    private TripMeter.Fix stored;             // place of the last point kept
    private double storedAt;                 // and its time (seconds). While standing, the place stays and only the time goes on
    private final Odometer odometer = new Odometer();
    private volatile int odo;                // odometer last read (in steps of 100 m, 0 if unknown)
    private int kept;                        // and at the last switch-off
    private String guide = Cluster.OFF, limit = Cluster.FREE;      // the guidance on the cluster now (Turn), the speed limit and the camera ahead
    private boolean lit; private int dark;   // the ignition was on during this drive / how many times in a row it was off since
    private double home = Double.NaN;        // distance of this drive when the ignition was last turned on (m). NaN = no need to compare with the odometer at ignition
    private double compared;                 // distance at which the numbers so far are written next
    private final Height height = new Height();
    private double gpsAlt = Double.NaN;      // altitude as given by GPS
    private double measured;                 // distance already reported to odometer
    private final ArrayDeque<int[]> rest = new ArrayDeque<>();        // energy values of the last 10 minutes standing in P, one per minute. At departure, they go into this drive as energy used in P
    private boolean justOn;                  // only at ignition is there anything before rest
    private double since = Double.NaN;       // how long the ignition can have been on at the first value in rest (seconds). NaN = that value is only where counting begins
    private long offAt;                      // since when the ignition is off (time since boot). 0 = it is on, or it cannot be told
    private boolean whole;                   // the car did not move in this ignition before this drive began: the cluster's number is about this drive. Saved from the start, so that it is still known if the head unit restarts right after departure
    private String owed;                     // a finished drive the cluster still has to give its number: id, EnergyMeter.ups, odometer. null = none. More than one id (1+2) if the cluster counts them as one
    private String with = "";                // the drives (1+) the cluster goes on counting in this ignition: its next final number is about them and this one
    private boolean mixed;                   // it goes on counting, but not after a drive that is known here: its next final number is not about this one alone
    private long askedAt; private int anew;  // when the car was last asked for it / how many times in a row the counters were smaller than at the end of that drive
    private volatile TripMeter.Fix lastFix;
    final Tunnel tunnel = new Tunnel();
    private final Load load;
    private int ticks;
    private long keptAt, savedAt;
    private long shownKmh = -1;              // cluster speed last sent to the screen
    private long shownAt;                    // when the numbers on the screen were last read
    private String sentKw;                   // power last sent to the screen
    private boolean plugged;                 // was charging
    private double lowKw, highKw; private int kwTimes;      // power over the last minute: lowest, highest, and number of changes. The range and the interval while driving are not known yet
    private String sent;                     // drive statistics last sent to the screen. Not sent again if unchanged
    private long told;                       // positions come 5 times a second, but the screen is told only once a second (drawing the map again costs)
    private long goMs;                       // when it started moving. 0 = standing
    private double late;                     // how many seconds before f.t the last position was from
    private int made;                        // number of points of this drive that have their final place on the screen. The screen uses it to see whether it missed any
    private final List<int[]> fresh = new ArrayList<>();      // points not sent to the screen yet
    private boolean counts;                  // has reported a number of satellites above 0 at least once
    private int heard;                       // number of positions received in this drive, and when counting began
    private long heardAt;
    private boolean redo;                    // the earlier route was corrected: the screen has to fetch it again
    private final OnRoad road = new OnRoad() {
        private final RoadMap map = roads();
        @Override void read(final double lat, final double lon) {
            nets.post(new Runnable() { @Override public void run() {
                long begun = SystemClock.elapsedRealtime(); Streets got = null;
                try { got = map.around(lat, lon); } catch (RuntimeException | OutOfMemoryError e) { Log.w(TAG, "roads not read", e); }
                final Streets s = got; final long ms = SystemClock.elapsedRealtime() - begun;
                rec.post(new Runnable() { @Override public void run() { net(s, SystemClock.elapsedRealtime() / 1000.0, ms); } });
            } });
        }
        @Override void placed(int[] p) { made++; if (listener != null) fresh.add(p); else fresh.clear(); }
        @Override void note(String line) { Recorder.this.note("signals", line); }
    };
    private final Set<Long> matching = new HashSet<>();       // finished drives that match is working on

    private Recorder(Context c) {
        app = c;
        load = new Load(new File("/proc"), c.getPackageName());
        HandlerThread t = new HandlerThread("rec"), n = new HandlerThread("nets", 5), w = new HandlerThread("ways", Process.THREAD_PRIORITY_BACKGROUND);       // the car drives on while nets reads: at BACKGROUND it could come too late when the car is busy
        t.start(); n.start(); w.start();
        rec = new Handler(t.getLooper()); nets = new Handler(n.getLooper()); ways = new Handler(w.getLooper());
        store = new Store(c);
        prefs = c.getSharedPreferences("web", Context.MODE_PRIVATE);
        vehicle = new Vehicle(c);
        battery = new Battery(c, t.getLooper()) { @Override void note(String line) { Recorder.this.note("signals", line); } };
        tunnel.load(prefs.getString("speed", ""));
        tunnel.road = new Road(roads());
    }
    /** The roads of the maps in the car. Each thread needs its own */
    private RoadMap roads() { return new RoadMap() { @Override List<File> at(double lat, double lon) { return MapTiles.get((Application) app).near(lat, lon); } }; }

    public void setListener(Listener l) { listener = l; }
    /** The last position received { latitude, longitude }, or null if there is none yet. Used to choose the map of the right country. */
    double[] where() { TripMeter.Fix f = lastFix; return f == null ? null : new double[] { f.lat, f.lon }; }
    /** The same, or while there is none yet the last position from before the ignition was off. null if there has never been one. */
    double[] kept() { String[] at = place().split(","); return at.length < 2 ? null : new double[] { Integer.parseInt(at[0]) / 1e6, Integer.parseInt(at[1]) / 1e6 }; }
    public boolean auto() { return !"0".equals(prefs.getString("auto", "1")); }
    /** Whether a drive lasts until the ignition goes off, with all the standing in P. On until a person turns it off */
    public boolean idling() { return !"0".equals(prefs.getString("idle", "1")); }

    /** Starts receiving positions. May be called several times. */
    public void start() {
        rec.post(new Runnable() { @Override public void run() {
            if (started) return;
            started = true;
            long up = heardAt = SystemClock.elapsedRealtime();
            justOn = up < JUST_ON_MS;
            kept = Odometer.last(prefs.getString("odo", "")); unit = Integer.parseInt(prefs.getString("unit", "0"));
            odometer.load(prefs.getString("odo", ""), justOn ? up / 1000.0 : Double.NaN);
            note("signals", "recorder started " + up / 1000 + " s after power on" + (auto() ? "" : ", auto off"));
            LocationManager lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
            try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 200, 0, Recorder.this, rec.getLooper()); }
            catch (RuntimeException e) { Log.w(TAG, "no GPS provider", e); }
            altitudes(lm);
            navigation(); guidance();
            loss.part = Double.parseDouble(prefs.getString("share", String.valueOf(loss.part)));
            if (!"3".equals(prefs.getString("mended", ""))) try { store.mend(Double.parseDouble(prefs.getString("loss", "0.07"))); prefs.edit().putString("mended", "3").apply(); } catch (RuntimeException e) { Log.w(TAG, "old records not mended", e); }
            owed = prefs.getString("owed", ""); if (owed.isEmpty()) owed = null;
            clock(wall());         // continues an interrupted recording at once, before there is a position
            resendNow();
            rec.postDelayed(tick, 5000);
            rec.post(live);
        } });
    }

    /** Takes only the altitude out of what the stock navigation reports every 1 second. The same broadcast also carries coordinates, which are not read. */
    private void navigation() {
        app.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { height.nav(i.getDoubleExtra(NAVI_ALT, 0), SystemClock.elapsedRealtime() / 1000.0); }
        }, new IntentFilter(NAVI), null, rec);
    }

    /** Follows the guidance on the cluster. Without the permission there is no box on the map, and everything else goes on. The speed limits and cameras of the stock map have only been seen on Korean roads, so only that firmware is asked for them */
    private void guidance() {
        if (app.checkCallingOrSelfPermission(Manifest.permission.READ_LOGS) != PackageManager.PERMISSION_GRANTED) { note("signals", "guide: not allowed to read the log of the car"); return; }
        final boolean korean = Vehicle.korean(); note("signals", "guide: speed limits of the stock map " + (korean ? "on" : "off, this is not Korean firmware"));
        final ClusterLog log = new ClusterLog(korean) {
            @Override boolean shown() { return listener != null; }
            @Override int odometer() { return odo; }
            @Override boolean moving() { TripMeter.Fix f = lastFix; return f != null && f.speed > 1; }
            @Override void told(final String json) { rec.post(new Runnable() { @Override public void run() { guide = json; send("guide", json); } }); }
            @Override void limit(final String json) { rec.post(new Runnable() { @Override public void run() { limit = json; send("limit", json); } }); }
            @Override void note(final String line) { rec.post(new Runnable() { @Override public void run() { Recorder.this.note("signals", line); } }); }
            @Override void ask() { app.sendBroadcast(new Intent(Ahead.ASK).addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY | Intent.FLAG_RECEIVER_FOREGROUND)); }          // reaches only what is running already
        };
        app.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                try { log.answer(Ahead.of(i.getIntArrayExtra("code"), i.getIntArrayExtra("meters"), i.getStringArrayExtra("road"))); }
                catch (RuntimeException e) { Log.w(TAG, "turns that cannot be read", e); }
            }
        }, new IntentFilter(Ahead.TURNS), Ahead.NEEDS, rec);
        log.start();
    }

    /** Once, from 1 minute of satellite positions: writes how far the GPS and navigation altitudes are from the height above sea level in the satellite sentences (GGA), and which geoid height the device uses. This tells in the car why the altitude is off. In a garage the sentences come without satellites and with an altitude of 0: they do not count. */
    private void altitudes(final LocationManager lm) {
        lm.addNmeaListener(new GpsStatus.NmeaListener() {
            private int n, navs; private double sum, nav;
            @Override public void onNmeaReceived(long t, String s) {
                String[] a = s.split(",");
                if (a.length < 12 || !a[0].endsWith("GGA") || a[6].equals("0") || a[7].compareTo("04") < 0 || lastFix == null || lastFix.dark || Double.isNaN(gpsAlt)) return;
                try {
                    double gga = Double.parseDouble(a[9]), v = height.nav(SystemClock.elapsedRealtime() / 1000.0);
                    if (!Double.isNaN(v)) { navs++; nav += v - gga; }
                    sum += gpsAlt - gga; if (++n < 60) return;
                    note("signals", "altitude: " + r(sum / n, 10) + " m from GGA, navigation " + (navs == 0 ? "none" : r(nav / navs, 10) + " m from GGA") + ", geoid " + Double.parseDouble(a[11]) + " m, " + a[7] + " satellites");
                }
                catch (NumberFormatException e) { return; }
                lm.removeNmeaListener(this);
            }
        });
    }

    /** Every minute on the way: both altitudes side by side, to find out which of the two is right */
    private void heights() {
        if (meter == null || Math.abs(meter.distance - risen) < 100) return;
        risen = meter.distance; double gps = lastFix == null || lastFix.dark || gpsAlt == 0 ? Double.NaN : gpsAlt;
        note("signals", "altitude at " + r(risen / 1000, 10) + " km: gps " + high(gps) + ", navigation " + high(height.nav(SystemClock.elapsedRealtime() / 1000.0)));
    }
    private static String high(double m) { return Double.isNaN(m) ? "none" : Math.round(m) + " m"; }

    /** Measures the standing time and tells the screen even when positions stop. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long now = wall();
            clock(now);
            if (now - fixAt > 5000) lost();
            keep();
            if (++ticks % 12 == 1) {                 // Every 1 minute: shows in the car what to make lighter next
                String s = load.line();
                if (s != null) Log.i(TAG, "load: " + s + (listener == null ? ", screen away" : ", on screen") + (meter == null ? "" : ", recording") + (kwTimes == 0 ? "" : ", power " + r(lowKw, 10) + " to " + r(highKw, 10) + " kW, changed " + kwTimes + " times"));
                kwTimes = 0;
                heights();
            }
            rec.postDelayed(this, 5000);
        }
    };

    /** While the screen is visible: checks the cluster speed every 0.2 seconds, and energy, power and drive statistics every 0.4 seconds, and sends what changed. The position is sent only once a second, so the map is not drawn more often. */
    private final Runnable live = new Runnable() {
        @Override public void run() {
            if (SystemClock.elapsedRealtime() - clockAt >= 1000) clock(wall());       // notices a gear change within 1 second even without positions, as in an underground garage
            if (listener == null) shownKmh = -1;
            else {
                double v = vehicle.speed();
                long n = Double.isNaN(v) ? -1 : Units.of(unit).dial(v);       // whole part of the cluster value, in the unit on the screen
                if (n >= 0 && n != shownKmh) send("speed", "{\"kmh\":" + (Units.of(unit) == Units.MILES ? String.valueOf(r(v, 100)) : String.valueOf(n)) + "}");
                shownKmh = n;
                long now = SystemClock.elapsedRealtime();
                if (now - shownAt >= SHOW_MS) {
                    shownAt = now;
                    if (meter != null && own != null && gear != Gear.P) feed(vehicle.energy(false), false);
                    power();
                    summary();
                }
            }
            rec.postDelayed(this, listener == null ? 1000 : STEP_MS);
        }
    };

    /** Runs every 0.2 seconds while GPS is lost. Each position pushes it back, so normally it does not run. */
    private final Runnable guess = new Runnable() {
        @Override public void run() {
            long ms = wall(), now = SystemClock.elapsedRealtime();
            if (now - clockAt >= 1000) clock(ms);
            if (meter == null) return;
            if (gear != Gear.P) {
                TripMeter.Fix f = tunnel.step(now / 1000.0, vehicle.speed());
                if (f != null && record(f, ms)) { lastFix = f; fixAt = ms; show(f, meter); }
            }
            rec.postDelayed(this, gear == Gear.P ? 1000 : STEP_MS);
        }
    };
    private void await() { rec.removeCallbacks(guess); if (meter != null) rec.postDelayed(guess, GONE_MS); }

    @Override public void onLocationChanged(Location l) {
        TripMeter.Fix f = new TripMeter.Fix();
        f.t = l.getElapsedRealtimeNanos() / 1e9;
        f.lat = l.getLatitude(); f.lon = l.getLongitude();
        f.speed = l.hasSpeed() ? l.getSpeed() : 0;
        if (l.hasAltitude()) f.alt = l.getAltitude();
        // This car also reports how many satellites are in use (car log: satellites=0 means a position worked out from gyro and wheels). Without satellites the altitude counts as 0. A device that has never reported a number of satellites is not trusted on this
        int satellites = l.getExtras() == null ? -1 : l.getExtras().getInt("satellites", -1);
        if (satellites > 0) counts = true;
        if (satellites == 0 && counts) f.alt = 0;
        else if (satellites > 0 && satellites < 4) f.alt = Double.NaN;                     // it takes four to get an altitude. With fewer, the device holds on to an old value
        else if (satellites > 0 && f.alt == 0) f.alt = 0.1;                                // by the sea: it really is 0 m (this car reports in steps of 1 m). Kept apart from the 0 that means no satellites
        if (l.hasBearing()) f.bearing = l.getBearing();
        f.accuracy = l.hasAccuracy() ? l.getAccuracy() : 10;
        long ms = wall();
        double late = f.t;
        boolean measured = true;                 // the speed came from GPS
        heard++;
        if (lastFix != null && lastFix.guess) f.t = Math.max(f.t, lastFix.t + 0.01);         // if a position that arrives late is older than the time we have already continued to, it would be dropped for good
        else if (lastFix != null && f.t - lastFix.t < 0.15) return;
        clock(ms);
        double car = vehicle.speed();
        f.shown = car / 3.6;
        boolean moves = tunnel.moves(f, car);
        if (f.accuracy > 60 || f.lost(gear == Gear.P && !tunnel.open(), car)) {
            if (!moves || f.accuracy > 60) { tunnel.turn(f); return; }                     // same as no position: guess continues with the car's speed
            f.speed = tunnel.real(car);                                                    // the position is alive, only the speed is missing
            measured = false;
        }
        f.dark = f.alt == 0 && gear != Gear.P;                                             // a position the car GPS worked out from gyro and wheels
        if (!f.dark || meter == null) tunnel.real(f, car);
        if (measured && f.alt != 0 && f.accuracy <= 20 && vehicle.learn(f.t, f.speed * 3.6)) signals("changed");
        gpsAlt = f.alt;
        if (!f.dark && f.alt != 0 && !Double.isNaN(f.alt)) { f.alt = height.use(f.alt, SystemClock.elapsedRealtime() / 1000.0); f.step = height.step; }
        this.late = f.t - late;
        await();
        lastFix = f;
        fixAt = ms;
        if (f.speed > GO) { if (goMs == 0) goMs = ms; stillMs = 0; } else { goMs = 0; if (stillMs == 0) stillMs = ms; }
        if (hold && stillMs != 0 && ms - stillMs > HOLD_MS) hold = false;

        if (meter == null) {
            double was = idle.distance;
            if (!idle.feed(f)) return;
            if (listener != null) road.move(f, idle.distance - was); else road.rest(f);
            before.add(f); beforeMs.add(ms);
            if (before.size() > (goMs == 0 ? 6 : 50)) { before.remove(); beforeMs.remove(); }          // noticing by movement takes 2 seconds
            if (auto() && !hold && (gear == Gear.UNKNOWN || gear == Gear.WAITING) && goMs != 0 && ms - goMs >= 2000) begin(ms);
            else { show(f, idle); return; }
        } else if (!record(f, ms)) return;           // a position that jumped is not sent to the screen either
        show(f, meter);
    }

    private void show(TripMeter.Fix f, TripMeter m) {
        long now = SystemClock.elapsedRealtime();
        if (now - told < 900) return;
        told = now;
        position(f, m);
    }

    /**
     * The time now (ms). If the car's clock is set during a drive (GPS, user setting), all the times noted so far are moved by the same amount.
     * Otherwise the difference between start and end would be wrong: driving time would be cut, or a drive would be split too early in P. Time that passes is always measured with a clock that never goes back.
     */
    private long wall() {
        long up = SystemClock.elapsedRealtime(), now = System.currentTimeMillis() - up, by = now - clockBase;
        if (Math.abs(by) < CLOCK_MS) return clockBase + up;
        if (clockBase != 0) {
            if (startMs != 0) startMs += by; if (lastMs != 0) lastMs += by; if (activeMs != 0) activeMs += by; if (fixAt != 0) fixAt += by; if (goMs != 0) goMs += by; if (stillMs != 0) stillMs += by;
            for (int i = beforeMs.size(); i > 0; i--) beforeMs.add(beforeMs.remove() + by);
            if (meter != null) flush(true, Math.max(lastMs, activeMs));
            note("signals", "the clock moved " + by / 1000 + " s");
        }
        return (clockBase = now) + up;
    }

    /** For each position, and every 1 second without one: looks at the gear, measures the time and decides on start and end. Reads the energy values every 5 seconds (live does it more often while the screen is visible). */
    private void clock(long ms) {
        if (id == 0) resume(ms);
        int g = vehicle.gear();
        long now = SystemClock.elapsedRealtime();
        if (g != Gear.P) wrongP = false;
        else if (goMs != 0 && ms - goMs >= 2000 && ms - fixAt < 2000 && lastFix.speed > 4) wrongP = true;
        if (wrongP) { g = Gear.UNKNOWN; gearKnown = false; }
        if (g == Gear.P || g == Gear.NOT_P) gearKnown = true;
        vehicle.warm();
        if (now - unitAt >= (listener == null ? 5 : 1) * UNIT_MS) { unitAt = now; unit(); }
        miles(clockAt != 0 && g != Gear.P && ms - fixAt > GONE_MS ? (now - clockAt) / 1000.0 : 0);
        if (now - askedAt >= ENERGY_MS) { askedAt = now; try { int n = vehicle.trip(); if (!came(n, now) && owed != null) ask(n); if (n > 0) mixed = with.isEmpty() && vehicle.goesOn(); } catch (RuntimeException e) { Log.w(TAG, "last drive not settled", e); owed = null; with = ""; } }
        if (meter == null) {
            // from the moment the gear leaves P. Starts even without a position, as in an underground garage
            if (g == Gear.NOT_P && gear != Gear.NOT_P) hold = false;
            if (g == Gear.NOT_P && auto() && !hold) begin(ms);
            else if (g == Gear.NOT_P) forget();        // driving without recording
            else if (g == Gear.P && vehicle.energyReady() && (energyAt == 0 || now - energyAt >= REST_MS)) {
                energyAt = now; if (rest.isEmpty()) recall(ms); rest.add(vehicle.energy(true));
                if (!idling()) while (rest.size() > PARKED_MS / REST_MS) { rest.remove(); justOn = false; since = Double.NaN; }
                if (offAt == 0) { StringBuilder s = new StringBuilder().append(ms).append(',').append(since); for (int v : rest.peek()) s.append(',').append(v); prefs.edit().putString("on", s.toString()).apply(); }
            }
        } else {
            boolean was = gear != Gear.P, is = g != Gear.P;
            time.feed(clockAt == 0 ? 0 : (now - clockAt) / 1000.0, gear, g);
            if (idling() || is && (g == Gear.NOT_P || meter.speed > 0)) activeMs = ms;
            if (now - energyAt >= ENERGY_MS || was != is) { energyAt = now; measure(g == Gear.P); if (idling()) ignition(); }
            if (was && !is) { road.settle(); give(tunnel.park()); }
            if (was != is) parked(!is);
            if (!is && (was || now - savedAt >= PARK_SAVE_MS)) { savedAt = now; flush(true, Math.max(lastMs, activeMs)); remember(); }          // written at once, so that it is kept even if the ignition goes off right after P. Energy used while standing (heating) is kept too
            if (meter.distance >= compared) { compared = meter.distance + COMPARE; note("signals", "so far " + compare()); note("signals", road.report()); }
        }
        clockAt = now;
        gear = g;
        if (meter != null && ms - activeMs > PARKED_MS && (auto() || g == Gear.P)) finish(activeMs);
        else if (meter != null && dark > 1 && g != Gear.NOT_P && idling()) { note("signals", "ignition off"); finish(ms); }
    }
    /**
     * Every 5 seconds: true if the ignition has just come on. n = the number of the cluster (Vehicle.trip), which is 0 while it is off.
     * The cluster counts from here on. The car's counters start earlier, with the high voltage: what they grew by while the car was heated up or charged before is not part of the next drive. So that one begins with the first values of this ignition.
     * If the app was not running yet when it came on, it can only be told from how much there is (EnergyMeter.sinceStart).
     */
    private boolean came(int n, long now) {
        if (n < 0) return false;
        boolean off = offAt != 0 && now - offAt >= 2 * ENERGY_MS;
        if (n == 0) {
            if (offAt == 0) offAt = now;
            if (!off && vehicle.ignition() == 1) offAt = 0;        // it is on, and the number is late, as it can be right after power-on
            if (off && !prefs.getString("on", "").isEmpty()) prefs.edit().putString("on", "").apply();
            return false;
        }
        offAt = 0;
        if (!off) return false;
        if (meter == null && !vehicle.energyReady()) justOn = true;                   // the counters begin with this ignition: nothing has come from them before
        else if (meter == null) { forget(); energyAt = now + ENERGY_MS - REST_MS; }        // the values of this ignition are there a few seconds later
        anew = 2; note("signals", "ignition on"); return true;
    }
    /** Nothing that was used until now is part of the next drive */
    private void forget() {
        rest.clear(); justOn = false; since = Double.NaN; energyAt = 0;
        if (!prefs.getString("on", "").isEmpty()) prefs.edit().putString("on", "").apply();
    }
    /** Before the first value goes into rest. If the app or the head unit was down since the ignition came on, the first value from before that is still there and comes first */
    private void recall(long ms) {
        since = justOn ? SystemClock.elapsedRealtime() / 1000.0 : Double.NaN;
        String[] s = prefs.getString("on", "").split(","); int[] e = new int[EnergyMeter.FLAGS.length];
        if (s.length != e.length + 2 || Math.abs(ms - Long.parseLong(s[0])) > REBOOT_MS) return;
        for (int i = 0; i < e.length; i++) e[i] = Integer.parseInt(s[i + 2]);
        since = Double.parseDouble(s[1]); rest.add(e);
    }
    /** Every 5 seconds while a drive lasts until the ignition goes off. The head unit often stays on for a while after that; if it goes off at the same time, resume() closes the drive */
    private void ignition() { int on = vehicle.ignition(); if (on == 1) { lit = true; dark = 0; } else if (on == 0 && lit) dark++; }
    /** Written down for resume(): the ignition can only go off in P. If the head unit restarts while driving, the drive goes on */
    private void parked(boolean p) { prefs.edit().putString("parked", p ? "1" : "0").apply(); }

    /** Reads the energy values. */
    private void measure(boolean parked) {
        if (!vehicle.hasEnergy()) return;
        int[] raw = vehicle.energy(true);
        feed(raw, parked);
        settle();
        steps(raw[EnergyMeter.TOTAL], vehicle.average());
    }
    /** The car's counters, and what was heard of the battery since the last time */
    private void feed(int[] raw, boolean parked) {
        energy.feed(raw, parked);
        energy.hear(battery.take());
        own = energy.by;
    }
    /** Writes to the log whenever the total output or the average efficiency of the car has moved on. The cluster counts in them on the way too, so this shows whether the number here could follow it more closely */
    private void steps(int now, int mean) {
        if (now < 0 || mean <= 0 || now == output && mean == average) return;
        output = now; average = mean;
        note("signals", "the car counts " + now * 100 + " Wh and " + mean + " on average at " + r(meter.distance / 1000, 100) + " km: " + Math.round(energy.used) + " Wh here, " + energy.report());
    }
    /** With or without what was used in P: the switch may have been changed since the last reading */
    private void settle() {
        if (own == null) return;
        energy.idling = idling(); energy.driving = time.driving;
        energy.count();
        if (energy.idling) energy.by = IDLE;
    }
    /**
     * The cluster counts from ignition on to ignition off and sends its final efficiency at the next ignition. Waits for that, and gives it to the last drive.
     * It counts as the next ignition only when the car's own counters have started over: a restart of the head unit alone also looks like one. The counter of the electronics also starts over when it is full, after hours: then the odometer at ignition is still from before that drive.
     * If the car was driven on after that drive, the number is not about it.
     * If the car was off only briefly, the cluster goes on counting. Then the drives stay separate records, and the final number, which comes after the last of them, goes to all of them.
     * n = the number of the cluster (Vehicle.trip)
     */
    private void ask(int n) {
        int[] raw = vehicle.energy(true); int now = EnergyMeter.ups(raw), at = vehicle.odometer();
        if (raw[EnergyMeter.CAPACITY] < 0 || now < 0 || at <= 0) return;
        String[] o = owed.split(","); int end = Integer.parseInt(o[2]), start = vehicle.startOdometer();
        boolean on = (start > 0 && start <= at ? start : at) - end > 1, goes = !on && start >= end && vehicle.goesOn();
        if (now < Integer.parseInt(o[1]) && !(start > 0 && start < end)) anew++;
        else if (anew < 2) { anew = 0; if (n > 0 && !goes) whole = false; }        // still the same ignition: the drive being recorded, if there is one, is not all of it
        if (goes && with.isEmpty()) note("signals", "the cluster goes on counting after the last drive");
        if (n > 0) with = goes ? o[0] + "+" : "";        // with the ignition off the car says neither
        if (anew < 2) return;
        double eff = vehicle.last();
        if (!on && (!vehicle.closed() || Double.isNaN(eff))) return;        // not here yet
        String s = null;
        try { s = on ? "the car was driven on after the last drive, so the number of the cluster is not about it" : eff == 0 ? "the cluster has no efficiency for the last drive" : store.confirm(o[0], eff, loss); } catch (RuntimeException e) { unsaved(e); }
        note("signals", s);
        prefs.edit().putString("share", String.valueOf(loss.part)).apply();
        if (owed.equals(prefs.getString("owed", ""))) prefs.edit().putString("owed", "").apply();
        owed = null; with = ""; anew = 0;
        send("trips", "{\"changed\":" + wall() + "}");
    }
    /** The car's counters at the end of the drive before, as long as it is not known that they have started over since */
    private int before() { try { return owed == null || anew > 0 ? 0 : Integer.parseInt(owed.split(",")[1]); } catch (RuntimeException e) { return 0; } }
    /** For ask(): only a drive with idling can equal the cluster, and only one that is all of this ignition. "" if this one is not. The drives before it come along if the cluster counts them as one */
    private String owes() { return whole && !mixed && idling() && id > 0 && odo > 0 && meter.distance >= TOO_SHORT ? with + id + "," + energy.ups + "," + odo : ""; }

    /** One line on this drive so far, with what the battery and the total output would give, to see which one is closest to the cluster. The two efficiencies the car sends go along, x10 as sent */
    private String compare() {
        int start = vehicle.startOdometer(), now = vehicle.odometer();
        return r(meter.distance / 1000, 100) + " km, " + Math.round(time.driving / 60) + " min, " + Math.round(energy.used) + " Wh, " + r(whole(meter.distance, energy.used), 100) + " km/kWh by " + energy.by + ", in P " + Math.round(energy.stood) + " Wh, battery " + Math.round(energy.remain0 - energy.remain) + " Wh, total output " + Math.round(energy.total) + " Wh, the cluster sends " + vehicle.trip() + " for the drive before and " + vehicle.average() + " on average; " + energy.report() + "; " + battery.report()
                + "; since ignition " + (start > 0 && now >= start ? (now - start) / 10.0 + " km" : "none") + ", moving " + vehicle.drove() + " s, standing " + vehicle.stood() + " s; navigation altitude " + (height.off == 0 ? "none" : r(height.off, 10) + " m from gps");
    }

    /**
     * Fills in the distance driven before the app was running. A stock service holds the odometer value from ignition. Called only when the number has just changed, so the error is about 50 m.
     * Does nothing if it has already been filled in (Odometer). The value may be left over from the previous ignition, so it is not trusted if it is lower than the odometer at the last switch-off.
     */
    private void sinceIgnition(int now) {
        int start = vehicle.startOdometer();
        if (kept <= 0 || start < kept || start > now || (now - start) * 100.0 > SystemClock.elapsedRealtime() / 1000.0 * 45) return;
        double lack = home + (now - start) * 100 - 50 - meter.distance;
        home = Double.NaN;
        if (lack <= 100) return;
        meter.distance += lack;
        note("signals", "distance +" + Math.round(lack) + " m from the odometer at ignition");
    }

    /** Corrects the measured distance each time the odometer changes. unseen = time not measured in which the car may have moved (seconds) */
    private void miles(double unseen) {
        TripMeter m = meter == null ? idle : meter;
        int now = vehicle.odometer();
        double fix = odometer.feed(now, m.distance - measured, unseen);
        if (meter != null) {
            m.distance = Math.max(0, m.distance + fix); if (fix > 45) note("signals", "distance +" + Math.round(fix) + " m from the odometer");
            if (!Double.isNaN(home) && odo > 0 && now > odo && unseen == 0) sinceIgnition(now);
        }
        if (now > 0) odo = now;
        measured = m.distance;
    }

    /** Once at power-on: a recording that a power cut left unfinished is continued if it is less than 10 minutes old, and closed otherwise. If a drive lasts until the ignition goes off, it is closed as soon as the head unit was off with the car in P. */
    private void resume(long ms) {
        id = -1;
        Store.Open o;
        try { o = store.open(); } catch (RuntimeException e) { unsaved(e); return; }
        if (o == null) return;
        byHand = String.valueOf(o.id).equals(prefs.getString("hand", ""));
        long off = ms - SystemClock.elapsedRealtime() - o.stop;        // how long it was off. Below 0 it was already being measured in this ignition (only the app restarted): counting it again would double it
        boolean old = ms - o.stop > PARKED_MS;
        if (ms < o.stop || (idling() ? off > 0 && (old || !"0".equals(prefs.getString("parked", ""))) : old)) {
            boolean keep = byHand || o.meter.distance >= TOO_SHORT;
            try { if (!keep) store.delete(o.id); store.closeAll(); } catch (RuntimeException e) { unsaved(e); }
            note("signals", "unfinished trip closed, " + (keep ? "kept" : "not kept: under 300 m")); if (keep) later(o.id);
            send("trips", "{\"changed\":" + ms + "}"); return;       // the screen may have read the list before this
        }
        id = o.id; startMs = o.start; lastMs = activeMs = o.stop; meter = o.meter; energy = o.energy; energy.loss = loss; time = new Gear(o.driving);
        measured = meter.distance;
        int had = 0; try { int[] all = soFar(); had = all.length / Store.POINT; again(all, 0); } catch (RuntimeException e) { Log.w(TAG, "points so far not read", e); }
        road.begin(had);
        own = null; lit = false; dark = 0; compared = meter.distance + COMPARE; battery.start();
        String p = prefs.getString("energy", "");
        try { if (p.startsWith(id + ",")) energy.load(p.substring(p.indexOf(',') + 1)); } catch (RuntimeException e) { Log.w(TAG, "energy so far not read: " + e); }
        if (justOn && off > 0 && (Double.isNaN(energy.motor) || !p.startsWith(id + ","))) energy.sinceStart(0, SystemClock.elapsedRealtime() / 1000.0);
        String mine = String.valueOf(id), all = owed == null ? "" : owed.split(",")[0]; whole = all.equals(mine) || all.endsWith("+" + mine);
        if (whole) { with = all.substring(0, all.length() - mine.length()); owed = null; }
        else whole = mine.equals(prefs.getString("whole", "")) && (off <= 0 || "0".equals(prefs.getString("parked", "")));       // cut off before it was long enough to be owed a number. If the head unit was off in P, it may be another ignition now
        if (off <= 0) gap((ms - o.stop) / 1000.0);
        if (justOn && off > 0) { home = meter.distance; early(); }
        forget();
        await();
        Log.i(TAG, "resumed after " + (ms - o.stop) / 1000 + " s");
    }

    /** The app went down and came back while driving: adds the time in between; the distance is filled in at the next odometer change (Odometer). sec = time since the last save (seconds) */
    private void gap(double sec) {
        String s = prefs.getString("odo", "");
        try {
            double extra = meter.distance - Double.parseDouble(s.split(",")[3]);
            if (extra >= 0) odometer.load(s, sec, extra);
        } catch (RuntimeException e) { Log.w(TAG, "distance of the gap is unknown"); }
        if (vehicle.gear() != Gear.NOT_P) return;
        time.driving += sec; meter.moving += sec;
        note("signals", "app was away for " + Math.round(sec) + " s");
    }

    /** Adds the time the car moved in this ignition before the app was running. Returns those seconds. */
    private double early() {
        double s = vehicle.drove() - (beforeMs.isEmpty() ? 0 : (wall() - beforeMs.peek()) / 1000.0);       // before is counted separately soon
        if (!(s > 0) || s > SystemClock.elapsedRealtime() / 1000.0) return 0;
        time.driving += s; meter.moving += s;
        return s;
    }

    private void begin(long ms) {
        meter = new TripMeter(); byHand = false;
        startMs = beforeMs.isEmpty() ? ms : beforeMs.peek();
        activeMs = lastMs = ms; count = made = 0; fresh.clear(); stored = null; time = new Gear(0); clockAt = energyAt = 0;
        heard = 0; heardAt = SystemClock.elapsedRealtime();
        tunnel.close(); road.begin(0); lit = false; dark = 0; parked(vehicle.gear() == Gear.P);
        energy = new EnergyMeter(); energy.loss = loss; own = null; battery.start();
        home = justOn ? 0 : Double.NaN; compared = COMPARE; whole = justOn || vehicle.odometer() > 0 && vehicle.odometer() == vehicle.startOdometer();
        if (justOn) startMs -= (long) (early() * 1000);
        if (rest.isEmpty()) recall(ms);
        if (!Double.isNaN(since)) energy.sinceStart(before(), since);
        for (int[] e : rest) energy.feed(e, true);
        forget();
        measure(false);
        id = -1;
        try { enter(); } catch (RuntimeException e) { unsaved(e); }
        while (!before.isEmpty()) record(before.remove(), beforeMs.remove());
        measured = meter.distance;
        remember();
        await();
        signals("trip started");
        send("trips", "{\"changed\":" + ms + "}");
    }

    private boolean record(TripMeter.Fix f, long ms) {
        double driven = -meter.distance;
        if (!meter.feed(f)) return false;
        driven += meter.distance;
        lastMs = ms;
        if (f.dark) { if (!f.guess) tunnel.follow(f); }
        else {
            if (tunnel.open()) { road.settle(); give(tunnel.join(f, late)); stored = null; redo = true; meter.distance += tunnel.gain; driven += tunnel.gain; tunnel.gain = 0; note("tunnel", tunnel.report); tunnel.report = null; }
            if (tunnel.news) { tunnel.news = false; prefs.edit().putString("speed", tunnel.save()).apply(); }
        }
        road.move(f, driven);
        // Keeps a point only after moving more than 8 m, after 3 m in a sharp turn (hairpins on a mountain road), or after 15 seconds
        double moved = stored == null ? 9 : TripMeter.metres(stored, f);
        boolean turning = stored != null && f.speed > 2 && Math.abs(Math.IEEEremainder(f.bearing - stored.bearing, 360)) >= 12;
        boolean still = stored != null && !f.dark && f.speed < 0.8 && meter.speed == 0 && (gear == Gear.P || moved < 15);       // GPS positions drift even when standing: do not move the place
        if ((still || moved < (turning ? 3 : 8)) && f.t - storedAt < 15) return true;
        if (!still) stored = f;
        storedAt = f.t;
        int[] p = OnRoad.point((int) ((ms - startMs) / 1000), stored.lat, stored.lon, Double.isNaN(meter.alt) ? Store.NO_ALT : (int) Math.round(meter.alt * 10), (int) Math.round(meter.speed * 100));
        if (f.dark) tunnel.hold(p); else add(p);
        road.add(p);
        if (gear == Gear.P) road.settle();
        return true;
    }

    /** The signals that came from the car, on one line: at the end of each drive and whenever the speed source changes. files/signals/signals.txt */
    private void signals(String when) {
        double sec = Math.max(1, (SystemClock.elapsedRealtime() - heardAt) / 1000.0);
        note("signals", when + ": " + vehicle.report() + (energy.by.isEmpty() ? "" : " by " + energy.by) + ", gps " + r(heard / sec, 10) + " per s" + (counts ? ", satellites given" : "") + (wrongP ? ", P while moving" : "") + (auto() ? "" : ", auto off") + ", odometer " + odometer.report());
    }

    /** One line of a record to be taken from the car later. No coordinates: Android/data/<app>/files/<name>/<name>.txt. tunnel = each time it leaves a tunnel (whether the error shrinks as it learns) */
    private void note(String name, String line) {
        if (line == null) return;
        Log.i(TAG, name + ": " + line);
        File dir = app.getExternalFilesDir(name);
        if (dir == null) return;
        File f = new File(dir, name + ".txt");
        if (f.length() > 1000000 && !f.renameTo(new File(dir, name + "-old.txt"))) Log.w(TAG, "note not put away");      // the one before is replaced
        try (FileWriter w = new FileWriter(f, true)) { w.write(new java.sql.Timestamp(System.currentTimeMillis()) + "  " + line + "\n"); }
        catch (IOException e) { Log.w(TAG, "note not written: " + e); }
    }

    private void add(int[] p) {
        if (count == points.length) { if (count >= MOST) return; points = Arrays.copyOf(points, count * 2); }      // only while nothing can be written
        System.arraycopy(p, 0, points, count, Store.POINT);
        count += Store.POINT; road.recorded(p);
        if (count % (CHUNK * Store.POINT) == 0) flush(true, lastMs);
    }

    /** Writes what was collected. If the storage is full, the app must not go down with it: the points stay in memory and go along with the next write that works. */
    private void flush(boolean open, long stop) {
        settle();
        try {
            if (id < 0) enter();
            store.save(id, startMs, stop, open, gearKnown, time.driving, meter, energy, points, count);
            count = 0;
            if (full) note("signals", "saved again");
            full = false;
        } catch (RuntimeException e) { unsaved(e); }
    }
    /** Opens the record of this drive. While that fails, id is -1. */
    private void enter() {
        id = store.begin(startMs);
        if (byHand) prefs.edit().putString("hand", String.valueOf(id)).apply();
    }
    private void unsaved(RuntimeException e) { if (!full) note("signals", "not saved: " + e); full = true; }

    private void finish(long stop) {
        if (meter == null) return;
        measure(gear == Gear.P);
        road.settle(); for (int[] p : tunnel.park()) add(p);
        time.driving = Math.min(time.driving, Math.max(0, stop - startMs) / 1000.0);       // a car where the gear cannot be read: without the 10 minutes spent waiting for the end
        boolean keep = byHand || meter.distance >= TOO_SHORT;
        if (keep) flush(false, stop); else try { store.delete(id); } catch (RuntimeException e) { unsaved(e); }
        if (keep && !owes().isEmpty()) { owed = owes(); anew = 0; prefs.edit().putString("owed", owed).apply(); }
        with = "";
        signals("trip finished" + (byHand ? " by hand" : "") + (keep ? "" : ", not kept: under 300 m"));
        note("signals", "trip " + compare()); note("signals", road.report());
        if (keep && id > 0) try { store.place(id, 0, road.moved()); again(id, store.all(id)); } catch (RuntimeException e) { Log.w(TAG, "roads not saved", e); }
        meter = null; measured = idle.distance; energyAt = 0; id = -1; count = 0;
        tunnel.close(); battery.stop();
        send("trip", "{\"on\":false}");
        send("trips", "{\"changed\":" + wall() + "}");
    }

    /** The points of a tunnel go into the record. They have been corrected and are put on the roads again, together with some of those before them */
    private void give(List<int[]> tunnel) {
        int from = Math.max(0, road.count() - 50);
        for (int[] p : tunnel) add(p);
        if (!tunnel.isEmpty()) try { int[] all = soFar(); if (all.length == road.count() * Store.POINT) again(Arrays.copyOfRange(all, from * Store.POINT, all.length), from); } catch (RuntimeException e) { Log.w(TAG, "points so far not read", e); }
    }
    /** All recorded points of this drive, also those that are not written yet */
    private int[] soFar() {
        int[] all = store.all(id); int n = all.length;
        all = Arrays.copyOf(all, n + count); System.arraycopy(points, 0, all, n, count);
        return all;
    }

    /** What is done with the places Follow.whole has found, on the recorder's thread. maps = the maps they are from */
    private interface Match { void got(int[] by, long maps); }
    /** Puts these points on the roads as a whole: better than what can be known on the way. Done on another thread. got hears null if there is no map of that place */
    private void match(final int[] all, final Match then) {
        ways.post(new Runnable() { @Override public void run() {
            long begun = SystemClock.elapsedRealtime(); final long maps = MapTiles.get((Application) app).state(); int[] got = null;
            try { got = Follow.whole(all, roads()); } catch (RuntimeException | OutOfMemoryError e) { Log.w(TAG, "points not put on the roads", e); }
            final int[] by = got; final long ms = SystemClock.elapsedRealtime() - begun;
            rec.post(new Runnable() { @Override public void run() { if (by != null) note("signals", "roads: " + by.length / 2 + " points as a whole in " + ms + " ms"); then.got(by, maps); } });
        } });
    }
    /** The same for points of the drive being recorded. from = the number of the first one */
    private void again(int[] all, final int from) {
        final TripMeter mine = meter;
        match(all, new Match() { @Override public void got(int[] by, long maps) { if (by != null && meter == mine) { road.put(from, by); redo = true; } } });
    }
    /** The same for a finished drive. The result is kept, and the screen hears of it */
    private void again(final long trip, int[] all) {
        if (!matching.add(trip)) return;
        match(all, new Match() { @Override public void got(int[] by, long maps) {
            matching.remove(trip); if (by == null) return;
            try { store.place(trip, maps, by); } catch (RuntimeException e) { Log.w(TAG, "roads not saved", e); return; }
            send("road", "{\"id\":" + trip + "}");
        } });
    }

    /** The same for the drive that ended with the ignition, once the head unit has started up. Whoever looks at it sooner has it done then (track) */
    private void later(final long trip) {
        rec.postDelayed(new Runnable() { @Override public void run() { try { if (store.placed(trip) == null) again(trip, store.all(trip)); } catch (RuntimeException e) { Log.w(TAG, "points not read", e); } } }, 60000);
    }

    /** The route as it is shown: every point at its place on the road, if it has one. For the drive being recorded also what is not written yet, and in a tunnel the points still being held, but not those that have no final place yet: they come with each position */
    private String track(long trip) {
        int[] all, by;
        if (meter != null && trip == id) {
            all = soFar(); by = road.moved(); int n = all.length; if (by.length / 2 != n / Store.POINT) by = new int[0]; List<int[]> held = tunnel.held();
            all = Arrays.copyOf(all, n + held.size() * Store.POINT);
            for (int[] p : held) { System.arraycopy(OnRoad.shown(p), 0, all, n, Store.POINT); n += Store.POINT; }
            all = Arrays.copyOf(all, Math.max(0, n - road.waiting() * Store.POINT));
        } else {
            all = store.all(trip); Store.Placed p = store.placed(trip); boolean fits = p != null && p.by.length / 2 == all.length / Store.POINT; by = fits ? p.by : new int[0];
            if (!fits || p.maps != MapTiles.get((Application) app).state()) again(trip, all.clone());
        }
        for (int i = 0; 2 * i < by.length && i < all.length / Store.POINT; i++) { all[i * Store.POINT + 1] += by[2 * i]; all[i * Store.POINT + 2] += by[2 * i + 1]; }
        return Store.line(all, Math.max(1500, all.length / Store.POINT / 8));       // a very long drive keeps more points: with fewer, its line would cut the bends and leave the road
    }

    private static final long UNIT_MS = 2000;                // each reading leaves a line in the car's log
    private long unitAt; private int unit, other = -1;       // the unit chosen in the car (Vehicle.unit), and another one read just now
    /** Follows the unit of the car. Kept, so that the screen has the right one before the car sends it and with the ignition off */
    private void unit() {
        int u = vehicle.unit();
        if (u < 0 || u == unit || u != other) { other = u; return; }          // only when it is read twice in a row
        unit = u; prefs.edit().putString("unit", String.valueOf(u)).apply(); note("signals", "the car shows " + Units.of(u).eff);
        shownKmh = -1; units();
    }
    private void units() { send("unit", "{\"unit\":" + unit + "}"); }

    private void send(String type, String json) { Listener l = listener; if (l != null) l.onDrive(type, json); }

    /** No position. If the last place is known, it is sent along: starting in an underground garage, the screen still shows roughly where the car is. */
    private void lost() {
        double[] on = lastFix == null ? null : road.now(); String[] at = (on == null ? place() : Math.round(on[0] * 1e6) + "," + Math.round(on[1] * 1e6)).split(",");
        send("pos", at.length < 2 ? "{\"fix\":false}" : "{\"fix\":false,\"lat\":" + at[0] + ",\"lon\":" + at[1] + "}");
    }
    private String place() { TripMeter.Fix f = lastFix; return f == null ? prefs.getString("at", "") : Math.round(f.lat * 1e6) + "," + Math.round(f.lon * 1e6); }
    /** The last position, for use after the ignition was off. Written inside the app only if the car has moved, at most once in 30 seconds. */
    private void keep() {
        long now = SystemClock.elapsedRealtime();
        if (lastFix == null || keptAt != 0 && now - keptAt < 30000 || place().equals(prefs.getString("at", ""))) return;
        keptAt = now;
        prefs.edit().putString("at", place()).apply();
        remember();
    }
    /** so that it continues after the ignition was off */
    private void remember() {
        String mine = meter == null ? "" : owes();
        prefs.edit().putString("odo", odometer.save() + "," + measured).putString("energy", meter == null ? "" : id + "," + energy.save()).putString("owed", mine.isEmpty() ? prefs.getString("owed", "") : mine).putString("whole", meter != null && whole ? String.valueOf(id) : "").apply();
    }

    private void position(TripMeter.Fix f, TripMeter m) {
        if (listener == null) return;
        try {
            double[] on = road.now();
            JSONObject o = new JSONObject().put("fix", true).put("lat", Math.round((on == null ? f.lat : on[0]) * 1e6)).put("lon", Math.round((on == null ? f.lon : on[1]) * 1e6)).put("kmh", r(m.speed * 3.6, 10))
                    .put("acc", Math.round(f.accuracy));
            if (!Double.isNaN(m.alt)) o.put("alt", r(m.alt, 10));
            if (!Double.isNaN(f.bearing)) o.put("dir", Math.round(f.bearing));
            if (meter != null) {
                o.put("sec", (lastMs - startMs) / 1000).put("path", numbers(fresh)).put("made", made);
                fresh.clear();
                if (road.waiting() > 0) o.put("open", numbers(road.open()));         // the points after them, whose places can still change
            }
            if (f.dark) o.put("guess", true);
            if (redo) { redo = false; o.put("redo", true); }
            send("pos", o.toString());
        } catch (JSONException e) { throw new RuntimeException(e); }
    }

    private static JSONArray numbers(List<int[]> points) {
        JSONArray a = new JSONArray(); for (int[] p : points) for (int k = 0; k < Store.POINT; k++) a.put(k == 3 && p[k] == Store.NO_ALT ? JSONObject.NULL : (Object) p[k]);
        return a;
    }

    /** Power in use now, kW. kw = everything together as a whole number, now = drivetrain, climate, electronics, battery care, charge = power coming in while charging (-1 if it cannot be read). Sent only when it changes. Empty if it cannot be read */
    private void power() {
        double[] now = vehicle.power(); double kw = now == null ? Double.NaN : EnergyMeter.sum(now); boolean known = !Double.isNaN(kw);
        String s = known ? "{\"kw\":" + Math.round(kw) + ",\"now\":[" + r(now[0], 100) + "," + r(now[1], 100) + "," + r(now[2], 100) + "," + r(now[3], 100) + "]}" : "{}";
        double plug = gear == Gear.NOT_P ? Double.NaN : vehicle.charging(); boolean in = !Double.isNaN(plug);           // only shown. Not part of the energy used or the efficiency
        if (in) s = s.substring(0, s.length() - 1) + (known ? "," : "") + "\"charge\":" + r(plug, 10) + "}";
        if (in != plugged) { plugged = in; note("signals", in ? "charging: " + r(plug, 10) + " kW (" + vehicle.plugged() + ")" : "charging ended"); }
        if (known) { lowKw = kwTimes == 0 ? kw : Math.min(lowKw, kw); highKw = kwTimes == 0 ? kw : Math.max(highKw, kw); }
        if (s.equals(sentKw)) return;
        if (known) kwTimes++;
        send("power", sentKw = s);
    }

    private void summary() {
        if (listener == null || meter == null) return;
        settle();
        TripMeter m = meter;
        try {
            JSONObject o = new JSONObject().put("on", true).put("id", id).put("start", startMs).put("sec", (Math.max(lastMs, activeMs) - startMs) / 1000).put("distance", r(m.distance, 1))
                    .put("moving", Math.round(m.moving)).put("maxSpeed", r(m.maxSpeed, 100)).put("climbed", r(m.climbed, 1)).put("descended", r(m.descended, 1))
                    .put("driving", Math.round(time.driving)).put("gear", gearKnown ? 1 : 0).put("parked", gear == Gear.P).put("method", energy.by).put("unsaved", full);
            String[] names = { "used", "total", "motor", "regen", "climate", "elec", "battery", "soc0", "soc" };
            double[] values = { energy.used, energy.total, energy.motor, energy.regen, energy.climate, energy.elec, energy.battery, energy.soc0, energy.soc };
            for (int i = 0; i < names.length; i++) if (!Double.isNaN(values[i])) o.put(names[i], r(values[i], 10));
            double eff = own == null ? Double.NaN : whole(m.distance, energy.used);
            if (!Double.isNaN(eff)) o.put("eff", r(eff, 100));
            if (!Double.isNaN(m.minAlt)) o.put("minAlt", r(m.minAlt, 1)).put("maxAlt", r(m.maxAlt, 1));
            String s = o.toString();
            if (!s.equals(sent)) send("trip", sent = s);
        } catch (JSONException e) { throw new RuntimeException(e); }
    }
    /** The efficiency (km/kWh). 0 right after departure, and 99.9 if hardly any energy was used after that (downhill) */
    static double whole(double m, double wh) { return Double.isNaN(wh) ? wh : wh > 20 ? Math.min(99.9, m / wh) : m < 300 ? 0 : 99.9; }
    private static double r(double v, int k) { return Math.round(v * k) / (double) k; }

    // ---- called from the screen. Answers are made on the rec thread ----
    public interface Reply { void done(String value); }

    public void ask(final String what, final String arg, final Reply reply) {
        rec.post(new Runnable() { @Override public void run() {
            String v = "";
            try { v = answer(what, arg); } catch (Exception e) { Log.w(TAG, what + " failed", e); }
            reply.done(v);
        } });
    }

    private String answer(String what, String arg) throws Exception {
        switch (what) {
            case "trips": { JSONArray a = store.list(200); return a.toString(); }
            case "usage": return store.usage(Long.parseLong(arg));
            case "track": return track(Long.parseLong(arg));
            case "delete": if (Long.parseLong(arg) != id) store.delete(Long.parseLong(arg)); return "1";
            case "startTrip": if (meter == null && lastFix != null) { hold = false; before.clear(); beforeMs.clear(); forget(); begin(wall()); byHand = true; prefs.edit().putString("hand", String.valueOf(id)).apply(); summary(); return "1"; } return "0";
            case "stopTrip": if (meter == null) return "0"; hold = byHand = true; stillMs = 0; finish(Math.max(lastMs, wall())); return "1";
            default: return "";
        }
    }

    /** The screen was opened again: send the current state once. */
    public void resend() {
        rec.post(new Runnable() { @Override public void run() { resendNow(); } });
    }
    private void resendNow() {
        sent = sentKw = null;
            shownKmh = -1; units(); send("guide", guide); send("limit", limit);
            if (meter != null) summary(); else send("trip", "{\"on\":false}");
            if (lastFix != null && wall() - fixAt < 5000) position(lastFix, meter != null ? meter : idle); else lost();
    }

    @Override public void onStatusChanged(String p, int s, Bundle b) { }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }
}
