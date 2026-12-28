package com.oneironauticks.driverecorder;

import android.os.Bundle;

/** The screen of the app. RecorderService calls it by this name. All the work is in Stage. */
public final class MainActivity extends Stage {
    @Override protected void onCreate(Bundle b) { Steps.begin("native"); super.onCreate(b); }
}
