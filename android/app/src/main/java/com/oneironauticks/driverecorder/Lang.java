package com.oneironauticks.driverecorder;

import java.util.Locale;

/** Language of the car. Everything except Korean is shown in English. When the language is changed in the car settings, Android first changes the app's default Locale and then tells us. */
public final class Lang {
    private Lang() { }
    public static boolean ko() { return Locale.getDefault().getLanguage().equals("ko"); }
}
