package com.oneironauticks.driverecorder;

import android.os.SystemClock;
import android.util.Log;

/** Logs how long each step of opening takes: the ruler for finding out in the car what to shorten next. */
public final class Steps {
    private static final long APP = SystemClock.elapsedRealtime();
    private static volatile long from = APP;
    private Steps() { }
    /** Start counting again from here. */
    static void begin(String what) {
        from = SystemClock.elapsedRealtime();
        Log.i("Engine", "opening: " + what + ", app up for " + (from - APP) + " ms, car on for " + from / 1000 + " s");
    }
    public static void at(String what) { Log.i("Engine", "opening +" + (SystemClock.elapsedRealtime() - from) + " ms: " + what); }
}
