package com.oneironauticks.driverecorder;

/**
 * Energy used in one drive. Does not depend on Android.
 *
 * Matches the formulas of the stock telematics (HKMC_TAppService) for the values it sends to Kia Connect.
 * energy left     = no. 49 x 2 Wh   (stock: x 3.6 x 2 = kJ, "calculatedSocKJ" → BatteryRemain.Value)
 * battery size    = no. 53 x 2 Wh   ("calculatedEnergyCapa")
 * total output    = no. 88 x 100 Wh ("realTotalPwrCsp", seems to start from 0 at every ignition)
 * motors (net of regen) = no. 71 + 72 Wh, signed 16 bit   regen = no. 89 + 90 Wh
 * climate = no. 66 Wh   electronics = no. 73 x 10 Wh   battery care = no. 68 x 100 + no. 52 Wh
 *
 * The energy used is the change in "energy left": it already includes regen and every loss, and it carries on across ignitions. But this car
 * sends it in jumps of 80 to 90 Wh (car log), so up to the first 2 kWh the gaps are filled with the sum of the 1 Wh items (motors + climate + electronics + battery).
 * If it cannot be read, the total output is used, and without that the battery %.
 *
 * This is also what the efficiency comes from: distance / energy used. The car sends an efficiency of its own (no. 22), but it stays the same during a whole drive
 * and only changes around ignition (car log: 2.5 from the first to the last meter of 18.6 km, while the battery gave 5.2), so it is not used.
 */
public final class EnergyMeter {
    public static final int REMAIN = 0, CAPACITY = 1, TOTAL = 2, MOTOR1 = 3, MOTOR2 = 4, REGEN1 = 5, REGEN2 = 6, CLIMATE = 7, ELEC = 8, HEATER = 9, COOLING = 10, SOC = 11;
    /** Numbers for HEVManager.getHEVStatus, in the order above. */
    public static final int[] FLAGS = { 49, 53, 88, 71, 72, 89, 90, 66, 73, 68, 52, 25 };
    /** Numbers for working out the power in use now: front and rear motor, climate, electronics, two for battery care. Reading these often leaves nothing in the car's log. */
    public static final int[] POWER = { 69, 70, 79, 36, 51, 67 };
    private static final int UNKNOWN = 65535;
    private static final double STEP = 100, FINE = 2000;       // Wh. How much the energy left changes at once / the stretch filled in with the sum of the items

    /**
     * Right after the head unit starts, every number is 0. If those zeros were taken as counters, the whole difference to the real values that follow would be added to this drive.
     * The battery size cannot be 0, so it tells the two apart. In the car log the other values arrived up to 1.4 seconds after the battery size.
     */
    public static final class Ready {
        private static final long SETTLE = 5000;
        private long since = -1;
        public boolean ok;
        /** capacity = the value read from no. 53, ms = a clock that never goes back */
        public boolean feed(int capacity, long ms) {
            if (!valid(capacity) || capacity == 0) since = -1; else if (since < 0) since = ms;
            return ok = since >= 0 && ms - since >= SETTLE;
        }
    }

    /** Counters (Wh). NaN if not read. Store saves and restores them as they are. */
    public double used = Double.NaN, total = Double.NaN, motor = Double.NaN, regen = Double.NaN, climate = Double.NaN, elec = Double.NaN, battery = Double.NaN;
    /** Energy left (Wh) and % at the start and now. What was charged on the way is added to remain0, so that it is saved along and never counts as less used. */
    public double remain0 = Double.NaN, remain = Double.NaN, soc0 = Double.NaN, soc = Double.NaN;
    /** How used was worked out: "remain", "total", "soc", or "" if there is none */
    public String by = "";
    /** Whether used also has what was used while standing in P (the switch "Include idling"). count() applies a change */
    public boolean idling = true;
    /** Energy used while standing in P (Wh), from the items. fed = the same while charging: it came from the charger and never left the battery */
    public double stood, fed;
    private double stoodAt, gained;                            // stood when this stop in P began / how much the energy left rose in this stop
    private boolean still;                                     // it was in P at the last reading
    private double cap = Double.NaN;

    /** Count from right after ignition: this car's counters go to 0 at ignition, so even the first value was used in this drive. Call before the first feed. */
    public void sinceStart() { zero = true; }
    private static final double EARLY = 2000;                  // Wh. If a counter is larger than this right after ignition, it did not start from 0
    private boolean zero;
    private static final double JUMP = 1000;                   // Wh. A gain this large at once is charging and not regen: the car was charged, and the first reading came after it had already left P
    private double[] before;

    /** raw = values read in the order of FLAGS (-1 if not read). parked = gear P. Called every 5 seconds, or every 0.4 seconds while the screen is visible. */
    public void feed(int[] raw, boolean parked) {
        cap = valid(raw[CAPACITY]) ? raw[CAPACITY] * 2.0 : Double.NaN;
        if (valid(raw[SOC]) && raw[SOC] <= 200) { soc = raw[SOC] / 2.0; if (Double.isNaN(soc0)) soc0 = soc; }
        double[] c = { mul(raw[TOTAL], 100), signed(raw[MOTOR1]), signed(raw[MOTOR2]), mul(raw[REGEN1], 1), mul(raw[REGEN2], 1), mul(raw[CLIMATE], 1), mul(one(raw[ELEC]), 10), mul(one(raw[HEATER]), 100), mul(raw[COOLING], 1) };
        if (before == null) { before = new double[c.length]; java.util.Arrays.fill(before, Double.NaN); still = parked; stoodAt = stood; }
        double was = parts();
        boolean less = false; for (int i = ONLY_UP; i < c.length; i++) if (c[i] < before[i]) less = true;
        if (less && !low) low = true;             // a value that never falls has fallen: the ignition was turned off and on so it started over, or one bad value came in. If it happens again next time, it did start over
        else {
            low = false; double[] d = new double[c.length]; for (int i = 0; i < d.length; i++) d[i] = grow(i, c[i], less);
            total = plus(total, d[0]); motor = plus(plus(motor, d[1]), d[2]); regen = plus(plus(regen, d[3]), d[4]); climate = plus(climate, d[5]); elec = plus(elec, d[6]); battery = plus(plus(battery, d[7]), d[8]);
            double more = still ? Math.max(0, parts() - was) : 0; if (gained > STEP) fed += more; else stood += more;
        }
        if (valid(raw[REMAIN]) && raw[REMAIN] > 0) {
            double now = raw[REMAIN] * 2.0;
            if (Double.isNaN(cap) || now <= cap * 1.1) {
                if (Double.isNaN(remain0)) remain0 = now + (zero ? parts() : 0);
                else if (parked && now > remain + (still ? 40 : 200) || now > remain + JUMP) { remain0 += now - remain; gained += now - remain; if (gained > STEP) { fed += stood - stoodAt; stood = stoodAt; } }       // a single step up when P goes in is regen
                remain = now;
            }
        }

        if (!parked || !still) { stoodAt = stood; gained = 0; }
        still = parked;
        count();
    }
    /** Works out used from the counters. Only after a feed */
    public void count() {
        double p = idling ? 0 : stood;
        if (!Double.isNaN(remain0)) { used = fine(remain0 - remain - p, parts() - fed - p); by = "remain"; }
        else if (!Double.isNaN(total)) { used = total - p; by = "total"; }
        else if (!Double.isNaN(soc0) && !Double.isNaN(cap)) { used = (soc0 - soc) / 100 * cap - p; by = "soc"; }
    }

    /** The less was used, the more the sum of the items counts. From 2 kWh on it is purely the change in energy left. If the two are far apart, the items are not trusted. */
    private double fine(double used, double parts) {
        double near = Math.max(0, 1 - Math.abs(used) / FINE);
        return Double.isNaN(motor) ? used : used + near * Math.max(-STEP, Math.min(STEP, parts - used));
    }
    /** Sum of the items: a little less than what leaves the battery, because losses are not in it */
    double parts() { return zero(motor) + zero(climate) + zero(elec) + zero(battery); }
    private static double zero(double v) { return Double.isNaN(v) ? 0 : v; }

    private static final int ONLY_UP = 3;                       // from this one on the values never fall (total output and motors go down with regen)
    private boolean low;
    /** How much one number grew since last time. Keeps adding up even if the car's counter goes back to 0 at ignition. Each number is counted on its own: if one is missing for a moment, the others are still right. again = it started over */
    private double grow(int i, double v, boolean again) {
        double b = before[i];
        if (Double.isNaN(v)) return v;
        before[i] = v;
        if (Double.isNaN(b)) return zero && Math.abs(v) <= EARLY ? v : 0;
        if (again && Math.abs(v) < Math.abs(b) * (i < ONLY_UP ? 0.5 : 1)) return v;
        double d = v - b;
        if (i == 1 || i == 2) d = d > 32768 ? d - 65536 : d < -32768 ? d + 65536 : d;         // the 16 bits wrapped around (motors, 32 kWh)
        return d;
    }
    private static double plus(double sum, double d) { return Double.isNaN(d) ? sum : zero(sum) + d; }

    /** Totals by use (Wh). Compared with the stock energy tab */
    public String report() { return "motor " + Math.round(motor) + " regen " + Math.round(regen) + " climate " + Math.round(climate) + " electronics " + Math.round(elec) + " battery care " + Math.round(battery) + " Wh"; }

    /** Power in use now, kW: drivetrain (negative when regen is larger), climate, electronics, battery care. raw = values read in the order of POWER. The drivetrain is NaN if the motors cannot be read. Same math as the power usage on the stock split screen. */
    public static double[] powers(int[] raw) {
        return new double[] { add(motor(raw[0]), motor(raw[1])), watt(raw[2], 1000, 20) / 1000, watt(raw[3], 255, 10) / 1000, (watt(raw[4], 255, 20) + watt(raw[5], 255, 100)) / 1000 };
    }
    /**
     * Whether the car is charging. The rule of the stock EV app (isCharging in TAppEV3, V040). alarm = no. 62, way = no. 63: 1 and 3 are AC, 2 and 4 are DC fast charging.
     * In the car log these were 8 and 1 during AC charging, 2 right after plugging in, 0 and 0 after unplugging.
     */
    public static boolean charging(int alarm, int way) { return alarm == 10 || (alarm == 7 || alarm == 8 || alarm == 11) && (way == 1 || way == 2); }
    /** Their sum: the power leaving the battery now */
    public static double power(int[] raw) { return sum(powers(raw)); }
    static double sum(double[] kw) { double all = 0; for (double v : kw) all += v; return all; }
    /** Signed kW in 10 bits. Both ends mean there is no value */
    private static double motor(int v) { int kw = v > 511 ? v - 1024 : v; return v < 0 || v > 1023 || Math.abs(kw) > 500 ? Double.NaN : kw; }
    /** none = from this value on it means "no value". Only climate comes in two bytes: with strong heating it goes above 255 (5.1 kW) */
    private static double watt(int v, int none, int unit) { return v < 0 || v >= none ? 0 : v * unit; }

    private static boolean valid(int v) { return v >= 0 && v != UNKNOWN; }
    /** Values that come in one byte (no. 73, 68): 255 means "no value". The stock energy tab reads them the same way */
    private static int one(int v) { return v == 255 ? -1 : v; }
    private static double mul(int v, double k) { return valid(v) ? v * k : Double.NaN; }
    private static double signed(int v) { return !valid(v) ? Double.NaN : v > 32767 ? v - 65536 : v; }
    /** A car with only a front or only a rear motor: count the one it has. */
    private static double add(double a, double b) { return Double.isNaN(a) ? b : Double.isNaN(b) ? a : a + b; }
}
