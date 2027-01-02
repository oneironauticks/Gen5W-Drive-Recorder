package com.oneironauticks.driverecorder;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Values read from the car: whether the gear is in P, speed, energy counters, efficiency and odometer of the cluster, records since ignition. Only reads. Outside a car, or if blocked, the answer is "unknown".
 * Calls the classes of the stock firmware directly, whether or not other modules are installed.
 */
final class Vehicle {
    private static final long AGAIN = 10000;
    private static final int ODO = 31, TRIP = 22, RESET = 23, AVERAGE = 2, UNIT = 1, DIGIT = 48;
    private final Context app;
    private Object info, hev, bcm, record;
    private Method gearP, status, shown, lit, micom, home, drove, stood, mains, evse;
    private final Set<String> told = new HashSet<>(), absent = new HashSet<>();        // log each thing only once / classes this car does not have
    private long triedAt;
    private final EnergyMeter.Ready ready = new EnergyMeter.Ready();
    private final SpeedRule rule = new SpeedRule();
    private final SharedPreferences prefs;

    Vehicle(Context c) {
        app = c;
        prefs = c.getSharedPreferences("web", Context.MODE_PRIVATE);
        rule.load(prefs.getString("carSpeed", ""));
        connect();
    }

    /** The constructor of a stock manager throws if its service is not up yet (V040: "cannot get service instance"). warm() calls it again until it connects. */
    private void connect() {
        triedAt = SystemClock.elapsedRealtime();
        if (info == null && (info = make("com.hkmc.micom.VehicleInfoManager")) != null) { gearP = method(info, "getGearPStatus"); micom = method(info, "getVehicleSpeed"); }
        if (bcm == null && (bcm = make("com.hkmc.bcm.BCMManager")) != null) { shown = method(bcm, "getSpeed_KMHUnit"); lit = method(bcm, "getIGNStatus"); }
        if (hev == null && (hev = make("com.hkmc.hev.HEVManager")) != null) status = method(hev, "getHEVStatus", int.class);
        // counted by the stock telematics at every ignition. It starts before us, so it fills in the time before the app was running
        if (record == null && (record = make("com.hkmc.telematics.hscan.tm_interface.TM_HSCANAdapter")) != null) { home = method(record, "getStartOdometer", byte.class); drove = method(record, "getCarInfoEnginDriveTime"); stood = method(record, "getCarInfoEnginIdleTime"); mains = method(record, "getCCM_EvseMainsPwr"); evse = method(record, "getVCMS_EvsePwrDis"); }
    }
    /** Whether this is Korean firmware. The second part of its name is the country: CVEV.KOR.0000.V040.001.261103 */
    static boolean korean() {
        try { return String.valueOf(Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, "ro.build.product")).matches("[^.]+\\.KOR\\..*"); }
        catch (Exception | LinkageError e) { return false; }
    }
    private Object make(String name) {
        if (absent.contains(name)) return null;
        try {
            Class<?> c = Class.forName(name);
            if (!name.endsWith("Adapter")) return c.getConstructor(Context.class).newInstance(app);
            Object o = c.getMethod("getDefaultAdapter", Context.class).invoke(null, app);
            if (o == null) say(name + " not ready", new IllegalStateException("no service"));
            return o;
        }
        catch (ClassNotFoundException | NoSuchMethodException | LinkageError e) { absent.add(name); say(name + " not in this car", e); }
        catch (Throwable e) { say(name + " not ready", e); }
        return null;
    }
    private Method method(Object o, String name, Class<?>... args) {
        try { return o.getClass().getMethod(name, args); } catch (Throwable e) { say(name + " not in this car", e); return null; }
    }
    private void say(String what, Throwable e) { if (told.add(what)) Log.w("Vehicle", what + ": " + (e.getCause() == null ? e : e.getCause())); }

    /** 1 = P, 0 = R/N/D (as the stock rear camera and navigation use it). 2 = not received yet. Any other value and a failure mean unknown. */
    int gear() {
        double v = read(info, gearP);
        return v == Gear.P || v == Gear.NOT_P || v == Gear.WAITING ? (int) v : Gear.UNKNOWN;
    }

    /** Speed now in km/h, or NaN if the source is not decided yet (the GPS speed is used). SpeedRule has the rule */
    double speed() { return rule.speed(read(bcm, shown), read(info, micom)); }

    /** For each GPS speed (km/h) under satellites: compares it with the car's speed values. t = seconds. true if the source changes */
    boolean learn(double t, double gps) {
        rule.learn(t, gps, read(bcm, shown), read(info, micom));
        if (!rule.news) return false;
        rule.news = false;
        prefs.edit().putString("carSpeed", rule.save()).apply();
        return true;
    }

    /** One line on what comes from the car. No coordinates and nothing that identifies the car. Energy is also written as received (number=value), to check the formulas later. */
    String report() {
        StringBuilder raw = new StringBuilder();
        for (int i : EnergyMeter.FLAGS) raw.append(raw.length() == 0 ? " (" : " ").append(i).append('=').append(status(i));
        for (int i : EnergyMeter.POWER) raw.append(' ').append(i).append('=').append(status(i));
        // To compare: 31 = odometer x0.1 km, 22 = efficiency of the ignition before this one x0.1 (trip), 23 = it started over, 2 = average efficiency of the cluster x0.1, 1 and 48 = their unit (0 = km/kWh, 1 = kWh/100km, 2 and 3 = mi/kWh) and 1 = no decimals, start = odometer at ignition
        for (int i : new int[] { ODO, TRIP, RESET, AVERAGE, UNIT, DIGIT }) raw.append(' ').append(i).append('=').append(status(i));
        return rule.report() + ", cluster " + says(read(bcm, shown)) + ", micom " + says(read(info, micom)) + ", gear " + (gear() == Gear.UNKNOWN ? "none" : gear() == Gear.WAITING ? "waiting" : gear() == Gear.P ? "ok P" : "ok not P")
                + ", energy " + (status(EnergyMeter.FLAGS[EnergyMeter.CAPACITY]) < 0 ? "none" : ready.ok ? "ok" : "waiting") + raw + " start=" + startOdometer() + ")";
    }
    private static String says(double v) { return v >= 0 ? "ok" : "none"; }

    private double read(Object o, Method m, Object... args) {
        if (m == null) return Double.NaN;
        try { return ((Number) m.invoke(o, args)).doubleValue(); } catch (Throwable e) { say(m.getName() + " failed", e); return Double.NaN; }
    }
    private int status(int flag) { double v = read(hev, status, flag); return Double.isNaN(v) ? -1 : (int) v; }

    /** Whether the ignition is on: 1 or 0, -1 if it cannot be read. One of the two stock services always answers "off", so 0 only means something after a 1. Each call leaves a line in the car's log */
    int ignition() { if (lit != null) try { return Boolean.TRUE.equals(lit.invoke(bcm)) ? 1 : 0; } catch (Throwable e) { say("getIGNStatus failed", e); } return -1; }
    /** Odometer, in steps of 100 m. -1 if it cannot be read */
    int odometer() { return status(ODO); }
    /** Odometer when the ignition was last turned on, or when the head unit came back after that, in steps of 100 m. -1 if it cannot be read */
    int startOdometer() { double km = read(record, home, (byte) 1); return km > 0 ? (int) Math.round(km * 10) : -1; }
    /** Time moving and time standing in this ignition (seconds). NaN if it cannot be read */
    double drove() { return read(record, drove); }
    double stood() { return read(record, stood); }
    /** The final efficiency the cluster gave the ignition before this one, x10 as sent. -1 if it cannot be read */
    int trip() { return status(TRIP); }
    /** The same in km/kWh, whatever unit the cluster shows. NaN while the cluster has not sent it or its unit yet, 0 if there is none (1023): the car did not move in that ignition. The stock history converts it in the same way */
    double last() {
        int v = trip(), unit = unit(); double n = Math.min(v, 999) / (status(DIGIT) == 1 ? 1 : 10.0);
        return v >= 1023 ? 0 : v <= 0 || unit < 0 ? Double.NaN : unit == 1 ? 100 / n : unit > 1 ? n * 1.609344 : n;
    }
    /**
     * The unit the car shows its efficiency in: 0 = km/kWh, 1 = kWh/100km, 2 and 3 = mi/kWh. -1 if it is not known.
     * All values are 0 before they arrive and with the ignition off, and they arrive one by one. So a 0 only counts once the average efficiency, which the car sends next to it, is there too.
     */
    int unit() { int u = status(UNIT); return u > 3 || u == 0 && average() <= 0 ? -1 : u; }
    /** Whether the cluster has begun a new count in this ignition. Only then is last() the final number of the one before */
    boolean closed() { return status(RESET) == 1; }
    /** Whether the cluster goes on with the count of the ignition before, as it does if the car was off only briefly. Before its values arrive, and with the ignition off, both are 0 */
    boolean goesOn() { return trip() > 0 && status(RESET) == 0; }
    /** The average efficiency at the bottom of the cluster x10. Only for the log, and to see that the values are there */
    int average() { return status(AVERAGE); }
    boolean hasEnergy() { return status != null; }
    /** Whether all energy values have arrived (EnergyMeter.Ready) */
    boolean energyReady() { return ready.ok; }

    /** Called often: retries what is not connected yet and watches for the energy values. Does nothing once everything is there. */
    void warm() {
        if ((info == null || bcm == null || hev == null || record == null) && SystemClock.elapsedRealtime() - triedAt >= AGAIN) connect();
        if (status != null && !ready.ok) ready.feed(status(EnergyMeter.FLAGS[EnergyMeter.CAPACITY]), SystemClock.elapsedRealtime());
    }

    /** Power in use now, kW, by use (EnergyMeter.powers). null if unknown */
    double[] power() {
        if (!ready.ok) return null;
        int[] now = new int[EnergyMeter.POWER.length];
        for (int i = 0; i < now.length; i++) now[i] = status(EnergyMeter.POWER[i]);
        return EnergyMeter.powers(now);
    }

    private static final int VCMS = 60, ALARM = 62, WAY = 63, STATE = 29, FAST = 40, SLOW = 28, PORTABLE = 27, AC = 83, IDLE_MS = 5000, PLUG_MS = 2000;
    private long plugAt = -IDLE_MS; private double plug = Double.NaN; private boolean vcms; private String plugged = "";
    /**
     * Power coming in now while charging, kW (-1 if it cannot be read), NaN when not charging. Only shown: it is not part of the energy math.
     * Each read of these numbers leaves a line in the car's log, so they are read only every 5 seconds, or every 2 seconds while charging. V040 has no signal for the current (A). The stock screen shows kW too.
     */
    double charging() {
        long now = SystemClock.elapsedRealtime();
        if (now - plugAt < (Double.isNaN(plug) ? IDLE_MS : PLUG_MS)) return plug;
        plugAt = now; plugged = ""; plug = Double.NaN;
        boolean on, fast; vcms = vcms || status(VCMS) == 1;
        if (vcms) { int a = status(ALARM), w = a < 7 ? 0 : status(WAY); on = EnergyMeter.charging(a, w); fast = w == 2 || w == 4; if (on) plugged = "62=" + a + " 63=" + w; }
        else { on = status(STATE) == 1; fast = on && status(FAST) == 1; on = fast || on && (status(SLOW) == 1 || status(PORTABLE) == 1); if (on) plugged = fast ? "29=1 40=1" : "29=1"; }
        if (!on) return plug;
        // AC: no. 83 x0.1 kW (no value from 255 on). DC: whole kW, and like the stock telematics the second one is used if the first is 0 (511, all nine bits set, means no value)
        int ac = status(AC); double slow = ac >= 0 && ac < 255 ? ac / 10.0 : -1, quick = -1;
        if (fast || slow <= 0) { double a = read(record, mains), b = a > 0 && a < 511 ? a : read(record, evse); quick = b >= 0 && b < 511 ? b : -1; plugged += " mains=" + a + " evse=" + b; }
        plugged += " 83=" + ac;
        return plug = fast ? (quick > 0 ? quick : Math.max(slow, quick)) : slow > 0 ? slow : Math.max(slow, quick);
    }
    /** Why it was last taken as charging: the values as received. Written to the log */
    String plugged() { return plugged; }

    private final int[] raw = new int[EnergyMeter.FLAGS.length];
    /** All -1 if nothing has arrived yet. all = false: reads again only what keeps changing while driving (counters by use) and keeps the rest from last time. The battery size is always read, to see whether the values are alive */
    int[] energy(boolean all) {
        for (int i = 0; i < raw.length; i++) if (all || i != EnergyMeter.REMAIN && i != EnergyMeter.TOTAL && i != EnergyMeter.SOC) raw[i] = status(EnergyMeter.FLAGS[i]);
        if (!ready.feed(raw[EnergyMeter.CAPACITY], SystemClock.elapsedRealtime())) Arrays.fill(raw, -1);
        return raw.clone();
    }
}
