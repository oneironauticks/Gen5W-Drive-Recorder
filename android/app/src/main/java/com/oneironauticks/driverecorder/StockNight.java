package com.oneironauticks.driverecorder;

import android.app.UiModeManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Day or night, as the car decides it.
 *
 * <p>Where it comes from (stock files): the stock DisplaySettings and ThemeSettings apps call
 * {@code UiModeManager.setNightMode()} (display mode auto/day/night; auto follows the lamp,
 * {@code VideoSetupManager.getIlluminateStatus()}). So the stock result is the UiModeManager night mode.
 *
 * <p>Plain Android 4.4 copies that value into {@code Configuration.uiMode} only in car mode. Whether this car
 * does it always is unknown, so both are read:
 * <ol>
 *   <li>{@code UiModeManager.getNightMode()}: YES = night, NO = day.</li>
 *   <li>If it says AUTO (or cannot be read): the night flag of {@code Configuration.uiMode}.</li>
 * </ol>
 * Changes arrive by {@code onConfigurationChanged} (if the car updates the configuration) and by a light check
 * every 2 s while the screen is visible (if it does not). Raw values are logged under "StockNight".
 *
 * UNVERIFIED on the car.
 */
final class StockNight {

    interface Listener { void onNight(boolean night); }

    private static final String TAG = "StockNight";
    private static final long CHECK_MS = 2000;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    private Boolean last;
    private String lastRaw;

    StockNight(Context ctx) { app = ctx.getApplicationContext(); }

    /** Current value, computed now. */
    boolean now() { return read(app.getResources().getConfiguration()); }

    void start(Listener l) {
        listener = l;
        last = null;                      // send once even if unchanged
        main.removeCallbacks(tick);
        main.post(tick);
    }

    void stop() {
        listener = null;
        main.removeCallbacks(tick);
    }

    /** From Activity.onConfigurationChanged. */
    void onConfig(Configuration c) { push(read(c)); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (listener == null) return;
            push(now());
            main.postDelayed(this, CHECK_MS);
        }
    };

    private void push(boolean night) {
        Listener l = listener;
        if (l == null || (last != null && last == night)) return;
        last = night;
        l.onNight(night);
    }

    private boolean read(Configuration c) {
        int set = -1;
        try {
            UiModeManager um = (UiModeManager) app.getSystemService(Context.UI_MODE_SERVICE);
            if (um != null) set = um.getNightMode();
        } catch (RuntimeException e) {
            // keep -1: fall back to the configuration
        }
        boolean cfg = (c.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean night = set == UiModeManager.MODE_NIGHT_YES || (set != UiModeManager.MODE_NIGHT_NO && cfg);
        String raw = "getNightMode=" + set + " (0 auto, 1 day, 2 night) uiMode=0x" + Integer.toHexString(c.uiMode) + " -> " + (night ? "night" : "day");
        if (!raw.equals(lastRaw)) { lastRaw = raw; Log.d(TAG, raw); }
        return night;
    }
}
