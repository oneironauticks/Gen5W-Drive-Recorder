package com.oneironauticks.driverecorder;

/**
 * Decides where the car's speed is taken from. Does not depend on Android.
 *
 * The function and the unit that give the speed differ from car to car, so nothing is fixed in advance: each is compared with the GPS speed under satellites, and only one that matches is used.
 * 1. Cluster speed (BCMManager.getSpeed_KMHUnit): as it is, or halved if half of it matches (cars that send steps of 0.5 km/h)
 * 2. Micom speed (VehicleInfoManager.getVehicleSpeed): if it matches as it is
 * 3. If neither does: unknown (NaN), and the screen and the records use the GPS speed
 * The decision is saved and used from the next start on. If it keeps being off while driving, it is dropped and made again.
 */
final class SpeedRule {
    /** a cluster never shows less than the real speed, and at most 10% + 4 km/h more (UN R39). That is 1.3 times at 20 km/h. The margin below is for GPS being a little late */
    static final double LOW = 0.85, HIGH = 1.35, FROM = 20;
    private static final int SURE = 8, WRONG = 20;               // one per 1 second: 8 matches in a row and it is used, 20 misses in a row and it is dropped
    private static final double STEADY = 3;                       // km/h. If the speed changes by more than this within 1 second, do not compare

    /** candidates: { cluster x1, cluster x0.5, micom x1 } */
    private static final double[] UNIT = { 1, 0.5, 1 };
    private final int[] fits = new int[UNIT.length];
    private double cluster;                                       // cluster factor. 0 = not known yet
    private boolean micom;                                        // the micom speed matches
    private int clusterOff, micomOff;                             // misses in a row
    private double at = Double.NaN, was;                          // time of the last comparison (seconds) and the GPS speed then
    boolean news;                                                 // the decision changed: time to save

    /** Speed now in km/h, from what the two functions gave. NaN if nothing is decided or the value is odd. */
    double speed(double clusterRaw, double micomRaw) {
        double v = cluster > 0 ? clusterRaw * cluster : Double.NaN;
        if (v > 0 && v <= 400) return v;
        if (micom && micomRaw >= 0 && micomRaw <= 400) return micomRaw;
        return v == 0 ? 0 : Double.NaN;
    }

    /** For each position under satellites. t = seconds, gps = km/h */
    void learn(double t, double gps, double clusterRaw, double micomRaw) {
        if (t - at < 1) return;
        boolean steady = t - at < 3 && Math.abs(gps - was) <= STEADY;
        at = t; was = gps;
        if (!steady || !(gps >= FROM)) return;
        double[] raw = { clusterRaw, clusterRaw, micomRaw };
        for (int i = 0; i < fits.length; i++) fits[i] = fit(raw[i] * UNIT[i], gps) ? fits[i] + 1 : 0;
        clusterOff = cluster > 0 && !fit(clusterRaw * cluster, gps) ? clusterOff + 1 : 0;
        micomOff = micom && !fit(micomRaw, gps) ? micomOff + 1 : 0;
        if (clusterOff >= WRONG) { cluster = 0; clusterOff = 0; news = true; }
        if (micomOff >= WRONG) { micom = false; micomOff = 0; news = true; }
        for (int i = 0; i < 2; i++) if (cluster == 0 && fits[i] >= SURE) { cluster = UNIT[i]; news = true; }
        if (!micom && fits[2] >= SURE) { micom = true; news = true; }
    }
    private static boolean fit(double v, double gps) { return v >= gps * LOW && v <= gps * HIGH; }

    String save() { return cluster + "," + (micom ? 1 : 0); }
    void load(String s) {
        String[] v = s.split(",");
        if (v.length != 2) return;
        for (int i = 0; i < 2; i++) if (v[0].equals(String.valueOf(UNIT[i]))) cluster = UNIT[i];
        micom = v[1].equals("1");
    }
    /** A short note for the records */
    String report() { return "speed " + (cluster > 0 ? "cluster x" + cluster : micom ? "micom" : "gps") + (cluster > 0 && micom ? " (micom ok)" : ""); }
}
