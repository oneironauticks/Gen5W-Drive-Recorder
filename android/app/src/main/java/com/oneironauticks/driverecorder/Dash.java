package com.oneironauticks.driverecorder;

/**
 * Matches the energy used to the "drive info" efficiency on the cluster. Does not depend on Android.
 *
 * The cluster sends the efficiency since ignition in steps of 0.1 km/kWh (HEVManager no. 22). The stock EV app stores this same value in its drive history.
 * The unit follows the cluster setting (no. 1: 0 = km/kWh, 1 = kWh/100km, 2 and 3 = mi/kWh; no. 48: 1 means no decimals). It is converted to km/kWh the way the stock app does it for its history.
 * With energy used = distance / cluster efficiency, the efficiency on the screen, in the records and in the trend is the same number as on the cluster.
 * If the ignition is turned on twice within one drive (a short stop), the cluster starts again from 0, so each part is worked out on its own and added up.
 *
 * Whenever the cluster sends a value, that value is used, even if the recording started midway or our own measurement is far off.
 * One exception: the cluster goes on counting when a recording ends and the next one starts, until the ignition was off for a while. Its value then also contains the earlier drive, so the new drive uses our own measurement until the cluster starts over (before).
 * Our own measurement (EnergyMeter) is only used while the cluster has not sent a value yet (for the energy and the efficiency on the screen), and for the energy while it is stuck at 99.9.
 */
public final class Dash {
    /** no efficiency yet: right after ignition */
    public static final int NONE = 1023;
    private static final int MOST = 999;                       // it stops at 99.9: on a descent the real value is unknown

    private int raw = -1, none;                                // last efficiency x10 / how many times NONE came in a row
    private double at, base, own0, own = Double.NaN;           // at the start of the part: distance (m), energy used (Wh), energy we measured (Wh) / energy we measured by now
    private int unit, digit;                                   // no. 1 and no. 48 as they are. 0 if they cannot be read: km/kWh, one decimal
    private boolean again;                                     // the ignition is on again, and we do not know yet whether the cluster started over
    private boolean old;                                       // the value also counts a drive that was recorded before this one

    /** Whether the cluster value also counts a drive that was recorded before this one */
    public void before(boolean old) { this.old = old; }
    /** The unit the cluster shows the efficiency in. Call before feed */
    public void unit(int unit, int digit) { this.unit = unit; this.digit = digit; }
    /** Cluster efficiency in km/kWh */
    private double real() { double v = digit == 1 ? raw : raw / 10.0; return unit == 1 ? 100 / v : unit == 2 || unit == 3 ? v * 1.609344 : v; }

    /** Every second, when the energy was not measured again */
    public void feed(int now, double distance) { feed(now, distance, own); }
    /** Every time the energy is measured. now = no. 22 (-1 if it cannot be read), distance = distance of this drive (m), own = energy we measured (Wh) */
    public void feed(int now, double distance, double own) {
        this.own = own;
        if (now == NONE) {
            none++;
            if (again || none == 3 && raw > 0) { leg(distance); again = false; }                    // once or twice may be a wrong value
            return;
        }
        none = 0;
        if (now <= 0 || now > NONE) return;
        if (again && now != raw && (!old || raw > 0)) leg(distance);                                                    // it started over. If the value is unchanged it is still counting on
        again = false;
        raw = Math.min(now, MOST);
    }
    /** Keep the cluster value and refresh only the energy we measured (Wh): it is measured more often while the screen is visible */
    public void own(double own) { this.own = own; }
    /** The energy we measured (Wh), whatever the cluster says. NaN if there is none. Only for the log */
    public double own() { return own; }
    /** A new part begins. While our own measurement has not started, a part of a few hundred meters counts as nothing used: otherwise the whole drive would stay unknown. */
    private void leg(double distance) { double u = used(distance); if (!Double.isNaN(u) || distance - at > 300) base = u; at = distance; own0 = Double.isNaN(own) ? 0 : own; raw = -1; old = false; }

    /** Whether the cluster value is in use */
    public boolean on() { return raw > 0 && raw < MOST && !old; }
    /** The number the cluster shows right now, in km/kWh. 0 like the cluster if there is none yet for this drive, NaN in a car that does not send it */
    public double shown() { return raw > 0 && !old ? real() : none > 0 || old ? 0 : Double.NaN; }
    /** Energy used in this drive (Wh). NaN if unknown */
    public double used(double distance) { return base + (on() ? (distance - at) / real() : own - own0); }

    /** So that it continues after a power cut. trip = drive number */
    public String save(long trip) { return trip + "," + raw + "," + at + "," + base + "," + own0 + "," + own + "," + unit + "," + digit + "," + (old ? 1 : 0); }
    /** if the ignition was off longer than this (seconds), the cluster starts from 0 (owner's manual: about 3 minutes; sooner if the driver's door is opened) */
    public static final double RESET = 210;
    /** Continue the recording. off = how long the ignition was off (seconds), 0 = same ignition, only the app restarted. With nothing saved, continue from the distance and energy so far using our own measurement. */
    public static Dash load(String s, long trip, double off, double distance, double used) {
        Dash d = new Dash();
        try {
            String[] a = s.split(",");
            if (Long.parseLong(a[0]) != trip) throw new NumberFormatException("another trip");
            d.raw = Integer.parseInt(a[1]); d.at = Double.parseDouble(a[2]); d.base = Double.parseDouble(a[3]); d.own0 = Double.parseDouble(a[4]); d.own = Double.parseDouble(a[5]);
            d.unit(Integer.parseInt(a[6]), Integer.parseInt(a[7])); d.again = off > 0; d.old = a.length > 8 && a[8].equals("1");
        } catch (RuntimeException e) { d = new Dash(); d.at = distance; d.base = d.own0 = d.own = used; }
        if (off >= RESET) { d.leg(distance); d.again = false; }
        return d;
    }

    /** Both values side by side, to find out later which of the two was off: the cluster or our measurement */
    public String report(double distance) {
        double km = (distance - at) / 1000, mine = (own - own0) / 1000;
        return "cluster " + (raw > 0 ? Math.round(real() * 100) / 100.0 + (unit > 0 || digit > 0 ? " (sent " + raw + ", unit " + unit + ", digit " + digit + ")" : "") + (old ? " (with an earlier drive)" : "") : "none") + ", own " + (mine > 0.02 ? Math.round(km / mine * 100) / 100.0 : "none") + " km/kWh over " + Math.round(km * 10) / 10.0 + " km, using " + (on() ? "cluster" : "own");
    }
}
