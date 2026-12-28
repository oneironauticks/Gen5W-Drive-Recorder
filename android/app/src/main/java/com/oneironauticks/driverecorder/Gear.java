package com.oneironauticks.driverecorder;

/** Driving time by gear. Does not depend on Android. */
public final class Gear {
    /** WAITING = the head unit has just started and the car has not told us yet (up to 67 seconds in the car log). UNKNOWN = a car where it cannot be read. */
    public static final int P = 1, NOT_P = 0, UNKNOWN = -1, WAITING = 2;
    private static final double GIVE_UP = 120;       // seconds. If nothing comes for this long, treat it as unreadable and count anyway

    public double driving;                   // Time the gear was not in P (seconds)
    private double held;                     // time spent waiting for the gear. Added or dropped once we know

    public Gear(double driving) { this.driving = driving; }

    /** For the dt seconds since last time the gear was was, and now it is now. */
    public void feed(double dt, int was, int now) {
        if (was == WAITING) held += dt; else if (was != P) driving += dt;
        if (now == P) held = 0;
        else if (now != WAITING || held > GIVE_UP) { driving += held; held = 0; }
    }
}
