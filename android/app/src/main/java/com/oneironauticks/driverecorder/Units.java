package com.oneironauticks.driverecorder;

/**
 * The units on the screen. They follow the unit the car shows its efficiency in, like the stock electric car app: with mi/kWh, distances and speeds are in miles too.
 * Everything is measured and saved in km, km/h, metres and km/kWh, and only changed here when it is drawn. So a change in the car reaches the old drives as well.
 */
enum Units {
    KM("km/kWh", "km", "km/h", "m"), PER_100("kWh/100km", "km", "km/h", "m"), MILES("mi/kWh", "mi", "mph", "ft");

    /** What the screen shows now. Set on the main thread, also read by the threads that draw the graph and the photo */
    static volatile Units now = KM;
    /** The names: efficiency, distance, speed, altitude */
    final String eff, far, speed, high;
    Units(String eff, String far, String speed, String high) { this.eff = eff; this.far = far; this.speed = speed; this.high = high; }
    /** car = as the cluster sends it (Vehicle.unit) */
    static Units of(int car) { return car == 1 ? PER_100 : car > 1 ? MILES : KM; }

    private static final double KILO = 1000, MILE = 1609.344, FOOT = 0.3048;
    /** Metres in one unit of distance */
    double length() { return this == MILES ? MILE : KILO; }
    double speed(double kmh) { return kmh * KILO / length(); }
    /** A speed as the cluster shows it: only the whole part. The rest is for leftovers of the math, and the car changes miles with 1.609 */
    int dial(double kmh) { return (int) Math.floor(speed(kmh) + 0.03); }
    /** Metres or feet */
    long high(double m) { return Math.round(this == MILES ? m / FOOT : m); }
    /** An efficiency in km/kWh in this unit. 0 stays 0 */
    double eff(double e) { return this == PER_100 ? e > 0 ? 100 / e : e : e * KILO / length(); }

    /** The five speed colors begin every 30 km/h or 20 mph */
    int step() { return this == MILES ? 20 : 30; }
    int band(double kmh) { return Math.max(0, Math.min(4, (int) (speed(kmh) / step()))); }

    private static final double[] METRES = { 200000, 100000, 50000, 20000, 10000, 5000, 3000, 2000, 1000, 500, 200, 100, 50, 20, 10, 5 },
            FEET = { 100 * MILE, 50 * MILE, 20 * MILE, 10 * MILE, 5 * MILE, 3 * MILE, 2 * MILE, MILE, 2000 * FOOT, 1000 * FOOT, 500 * FOOT, 200 * FOOT, 100 * FOOT, 50 * FOOT, 20 * FOOT };
    /** The longest scale bar (m) that is no longer than most, if one metre is this many pixels */
    double ruler(double metre, double most) { double[] all = this == MILES ? FEET : METRES; for (double m : all) if (m * metre <= most) return m; return all[all.length - 1]; }
    /** "200 m", "3 km", "500 ft" */
    String scale(double m) { return m >= length() ? Math.round(m / length()) + " " + far : high(m) + " " + high; }
}
