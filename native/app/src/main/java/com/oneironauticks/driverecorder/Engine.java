package com.oneironauticks.driverecorder;

import org.mozilla.geckoview.GeckoRuntime;

/** Where MapUpdate asks whether it may use the network. Always ready, because MapUpdate is made only after the first map is shown (Stage) */
public final class Engine {
    private static final GeckoRuntime READY = new GeckoRuntime();
    private Engine() { }
    public static GeckoRuntime runtime() { return READY; }
}
