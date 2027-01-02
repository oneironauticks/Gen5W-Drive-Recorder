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
 * It has to give the efficiency of the instrument cluster, which seems to count everything that leaves the battery. Where the battery could be heard (BatteryMeter), that is what counts (hear). Everywhere else it is worked out from the counters:
 * the sum of the items (motors + climate + electronics + battery care), in steps of 1 to 10 Wh, and what they leave out. On two drives of 18 km the cluster came to 3.26 and 3.08 kWh and the items to 2.94 and 2.76 (car log). The energy left fell by more, 3.56 and 3.48.
 * One part of that is lost on the way to the motors and grows with what they drive with (Loss). Another goes with the time the car is out of P (ON), and the electronics take less from the battery than their counter says (ELECTRONICS): without these two, a slow drive or one with much standing comes out wrong.
 * If the motors cannot be read, the change in "energy left" is used, without that the total output, and then the battery %.
 *
 * The cluster does not send its efficiency while driving. No. 22 is the final one of the ignition before this one (Vehicle.last): a finished drive takes it over (Store.confirm).
 */
public final class EnergyMeter {
    public static final int REMAIN = 0, CAPACITY = 1, TOTAL = 2, MOTOR1 = 3, MOTOR2 = 4, REGEN1 = 5, REGEN2 = 6, CLIMATE = 7, ELEC = 8, HEATER = 9, COOLING = 10, SOC = 11;
    /** Numbers for HEVManager.getHEVStatus, in the order above. */
    public static final int[] FLAGS = { 49, 53, 88, 71, 72, 89, 90, 66, 73, 68, 52, 25 };
    /** Numbers for working out the power in use now: front and rear motor, climate, electronics, two for battery care. Reading these often leaves nothing in the car's log. */
    public static final int[] POWER = { 69, 70, 79, 36, 51, 67 };
    private static final int UNKNOWN = 65535;
    private static final double STEP = 100;                    // Wh. The energy left changes by up to this much at once
    private static final double ON = 4.5 / 60, ELECTRONICS = 0.86;                 // Wh per second out of P, and part of the counter. With these and Loss, the final numbers of the cluster come out on the two drives above and on one of 1 km with much standing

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

    /**
     * What is lost between the battery and the motors, as a part of the energy they drive with. The car does not send it on the way. It begins with what those drives give, and follows the final numbers of the cluster from then on (Store.confirm).
     */
    public static final class Loss {
        private static final double MEMORY = 15000;            // Wh. A drive with this much counts as much as everything before it
        public double part = 0.05;
        /** One more drive: driven = what the motors drove with, gap = how much more the cluster counted than the items (Wh) */
        public void learn(double driven, double gap) {
            if (!(driven > 0) || Double.isNaN(gap)) return;
            double own = Math.max(-0.05, Math.min(0.2, gap / driven));             // one odd drive must not spoil it
            part = Math.max(0, part + (own - part) * Math.min(0.5, driven / (driven + MEMORY)));
        }
    }
    public Loss loss = new Loss();
    /** Seconds out of P in this drive (Gear). To be set before each count */
    public double driving;

    /** Counters (Wh). NaN if not read. Store saves and restores them as they are. */
    public double used = Double.NaN, total = Double.NaN, motor = Double.NaN, regen = Double.NaN, climate = Double.NaN, elec = Double.NaN, battery = Double.NaN;
    /** Energy left (Wh) and % at the start and now. What was charged on the way is added to remain0, so that it is saved along and never counts as less used. */
    public double remain0 = Double.NaN, remain = Double.NaN, soc0 = Double.NaN, soc = Double.NaN;
    /** How used was worked out: "items", "remain", "total", "soc", or "" if there is none */
    public String by = "";
    /** Whether used also has what was used while standing in P (the switch "Include idling"). count() applies a change */
    public boolean idling = true;
    /** Energy used while standing in P (Wh), from the items. fed = the same while charging: it came from the charger and never left the battery */
    public double stood, fed;
    /** ups() at the last reading */
    public int ups;
    private double stoodAt, gained, rose;                      // stood when this stop in P began / how much the energy left rose in this stop / fed when it last rose
    private boolean still, again;                              // it was in P at the last reading / there has been a reading since this meter was made or loaded
    private double cap = Double.NaN;

    /**
     * Count from right after ignition: this car's counters go to 0 at ignition, so even the first value was used in this drive. Call before the first feed.
     * last = ups() of the drive before (0 if there is none). If the counters are not below it at the first reading, only the head unit restarted, and what they hold belongs to that drive.
     * sec = how long the ignition can have been on at the first reading, at most. The counters start with the high voltage, and that can come on earlier, to heat the car up or to charge it. Then the climate, the electronics and the battery care hold more than they can have used in this time.
     * The cluster leaves that out, so for these the drive begins at the first reading.
     */
    public void sinceStart(int last, double sec) { zero = true; floor = last; most = 10 + HEAT * sec; }
    private static final double EARLY = 2000;                  // Wh. If a counter is larger than this right after ignition, it did not start from 0
    private static final double HEAT = 8 / 3.6;                // Wh per second. A standing car does not use more, even when it heats at its strongest. The 10 Wh above are one step of the electronics
    private boolean zero, warmed; private int floor; private double most;
    /** What was used before the ignition came on and is not counted (Wh) */
    public double warm;
    private static final double JUMP = 1000;                   // Wh. A gain this large at once is charging and not regen: the car was charged, and the first reading came after it had already left P
    private double[] before;

    /** raw = values read in the order of FLAGS (-1 if not read). parked = gear P. Called every 5 seconds, or every 0.4 seconds while the screen is visible. */
    public void feed(int[] raw, boolean parked) {
        cap = valid(raw[CAPACITY]) ? raw[CAPACITY] * 2.0 : Double.NaN;
        if (valid(raw[SOC]) && raw[SOC] <= 200) { soc = raw[SOC] / 2.0; if (Double.isNaN(soc0)) soc0 = soc; }
        double[] c = { mul(raw[TOTAL], 100), signed(raw[MOTOR1]), signed(raw[MOTOR2]), mul(raw[REGEN1], 1), mul(raw[REGEN2], 1), mul(raw[CLIMATE], 1), mul(one(raw[ELEC]), 10), mul(one(raw[HEATER]), 100), mul(raw[COOLING], 1) };
        if (before == null) { before = new double[c.length]; java.util.Arrays.fill(before, Double.NaN); }
        if (!again) { again = true; still = parked; stoodAt = stood; }
        int up = ups(raw); if (up >= 0) { ups = up; if (floor > 0 && up >= floor) zero = false; floor = 0; }
        double was = parts(); warmed = zero(c[ONLY_UP + 2]) + zero(c[ONLY_UP + 3]) + zero(c[ONLY_UP + 4]) + zero(c[ONLY_UP + 5]) > most;
        int less = 0; for (int i = ONLY_UP; i < c.length; i++) if (c[i] < before[i]) less += i < ONLY_UP + 2 ? 2 : 1;          // regen alone is enough. The electronics alone also come back to 0 when their one byte is full
        if (less > 0 && !low) low = true;             // a value that never falls has fallen: the ignition was turned off and on so it started over, or one bad value came in. If it happens again next time, it did start over
        else {
            low = false; double[] d = new double[c.length]; for (int i = 0; i < d.length; i++) d[i] = grow(i, c[i], less > 0, less > 1);
            total = plus(total, d[0]); motor = plus(plus(motor, d[1]), d[2]); regen = plus(plus(regen, d[3]), d[4]); climate = plus(climate, d[5]); elec = plus(elec, d[6]); battery = plus(plus(battery, d[7]), d[8]);
            double more = still ? Math.max(0, parts() - was) : 0; if (gained > STEP) fed += more; else stood += more;
        }
        if (valid(raw[REMAIN]) && raw[REMAIN] > 0) {
            double now = raw[REMAIN] * 2.0;
            if (Double.isNaN(cap) || now <= cap * 1.1) {
                if (Double.isNaN(remain0)) remain0 = now + (zero ? parts() : 0);
                else if (parked && now > remain + (still ? 40 : 200) || now > remain + JUMP) { remain0 += now - remain; gained += now - remain; if (gained > STEP) { fed += stood - stoodAt; stood = stoodAt; rose = fed; } }       // a single step up when P goes in is regen
                else if (now < remain && gained > STEP) { stood += fed - rose; fed = rose; stoodAt = stood; gained = 0; }       // it falls again: unplugged. What was used since it last rose came from the battery
                remain = now;
            }
        }

        if (!parked || !still) { stoodAt = stood; gained = 0; }
        still = parked; read = !low && !(Double.isNaN(c[1]) && Double.isNaN(c[2]));
        count();
    }
    /** Works out used from the counters. Only after a feed */
    public void count() {
        double p = idling ? 0 : stood;
        if (!Double.isNaN(motor)) { used = parts() + lost() + more() - fed - p; by = "items"; }
        else if (!Double.isNaN(remain0)) { used = remain0 - remain - p; by = "remain"; }
        else if (!Double.isNaN(total)) { used = total - p; by = "total"; }
        else if (!Double.isNaN(soc0) && !Double.isNaN(cap)) { used = (soc0 - soc) / 100 * cap - p; by = "soc"; }
    }

    private double heard, same, heardP, sameP;                 // what left the battery while it was heard, in the sign the car gives it, and what the counters say for the same time (Wh). P = standing in P
    private double id, wh, counted; private boolean stand;     // the last one told: which count, its sum, and the counters and P at that time
    private boolean read;                                      // the last feed had counters
    private static final double APART = 100;                   // Wh
    /**
     * What BatteryMeter told last, right after a feed. From the one before to this one, what left the battery takes the place of what the counters grew by. null = nothing new: until there is, the counters go on alone.
     * While the car charges in P, the energy goes the other way. Then the counters count. What was heard leaving before that did not come from the charger, so it is settled (stoodAt).
     * Without counters (after a restart they come some seconds later) it waits: the next time covers both. Counters that come late even out as well, because both are sums.
     * Only if the two are far apart when P goes in, the car began to charge while nothing was read, and the counters count.
     */
    public void hear(double[] b) {
        if (b == null || !read) return;
        double all = parts() + lost(), out = b[BatteryMeter.WH] - wh, own = all - counted;
        if (id != 0 && b[BatteryMeter.ID] == id) {
            if (stand) { if (out * sign() > 0) { heardP += out; sameP += own; stoodAt = stood; } }
            else if (!still || Math.abs(Math.abs(out) - Math.abs(own)) < APART) { heard += out; same += own; }
        }
        id = b[BatteryMeter.ID]; wh = b[BatteryMeter.WH]; counted = all; stand = still;
    }
    /** Which sign of the current means "out of the battery": the one that comes closer to the counters */
    private int sign() { return (heard + heardP) * (same + sameP) < 0 ? -1 : 1; }
    /** How much more left the battery than the counters say, while it was heard. 0 if the two are too far apart: then something else was heard */
    private double more() {
        double d = sign() * (heard + (idling ? heardP : 0)) - same - (idling ? sameP : 0);
        return Math.abs(d) < 30 + 0.15 * (parts() + zero(regen)) ? d : 0;
    }

    /** Sum of the items, and what the car took just by being out of P */
    double parts() { return zero(motor) + zero(climate) + ELECTRONICS * zero(elec) + zero(battery) + ON * driving; }
    /** The same items as 1.0.5 counted them, with a share for the loss alone. Only for its records (Store.mend) */
    double plain(double share) { return zero(motor) + zero(climate) + zero(elec) + zero(battery) + share * driven(); }
    /** What the motors drove with, before regen is taken off (Wh). So it only grows, downhill too */
    double driven() { return Math.max(0, zero(motor) + zero(regen)); }
    private double lost() { return loss.part * driven(); }
    private static double zero(double v) { return Double.isNaN(v) ? 0 : v; }

    private static final int ONLY_UP = 3;                       // from this one on the values never fall (total output and motors go down with regen)
    private boolean low;
    /** How much one number grew since last time. Keeps adding up even if the car's counter goes back to 0 at ignition. Each number is counted on its own: if one is missing for a moment, the others are still right. again = a counter started over, all = every one did, with the ignition */
    private double grow(int i, double v, boolean again, boolean all) {
        double b = before[i];
        if (Double.isNaN(v)) return v;
        before[i] = v;
        if (Double.isNaN(b) && zero && warmed && i > ONLY_UP + 1) { warm += v; return 0; }
        if (Double.isNaN(b)) return zero && Math.abs(v) <= EARLY ? v : 0;
        if (all || again && Math.abs(v) < Math.abs(b) * (i < ONLY_UP ? 0.5 : 1)) return v;
        if (i == 0 && v == 0) { before[i] = b; return 0; }          // the total output goes to 0 with the ignition, while the others keep their values: nothing came back
        double d = v - b;
        if (i == 1 || i == 2) d = d > 32768 ? d - 65536 : d < -32768 ? d + 65536 : d;         // the 16 bits wrapped around (motors, 32 kWh)
        return d;
    }
    private static double plus(double sum, double d) { return Double.isNaN(d) ? sum : zero(sum) + d; }

    /**
     * Everything so far on one line, with the values of the car's counters it belongs to. The counters go on while the app or the head unit restarts: after load, the next feed adds what was used in between.
     * They start over when the ignition goes off and on, and grow() notices that too.
     */
    public String save() {
        StringBuilder s = new StringBuilder(); for (double v : new double[] { total, motor, regen, climate, elec, battery, remain0, remain, soc0, soc, stood, fed }) s.append(v).append(',');
        for (int i = 0; i < 9; i++) s.append(before == null ? Double.NaN : before[i]).append(',');
        return s.append(heard).append(',').append(same).append(',').append(heardP).append(',').append(sameP).toString();
    }
    public void load(String line) {
        String[] a = line.split(","); double[] v = new double[25]; for (int i = 0; i < (a.length < 25 ? 21 : 25); i++) v[i] = Double.parseDouble(a[i]);        // up to 1.0.5 there were 21
        total = v[0]; motor = v[1]; regen = v[2]; climate = v[3]; elec = v[4]; battery = v[5]; remain0 = v[6]; remain = v[7]; soc0 = v[8]; soc = v[9]; stood = v[10]; fed = v[11];
        before = java.util.Arrays.copyOfRange(v, 12, 21); again = false; heard = v[21]; same = v[22]; heardP = v[23]; sameP = v[24];
    }
    /** Sum of the car's counters that never fall while the ignition is on, Wh. If it is much smaller than before, the ignition was off in between: a restart of the head unit alone does not touch them. -1 if not read */
    public static int ups(int[] raw) {
        double[] c = { mul(raw[REGEN1], 1), mul(raw[REGEN2], 1), mul(raw[CLIMATE], 1), mul(one(raw[ELEC]), 10), mul(one(raw[HEATER]), 100), mul(raw[COOLING], 1) }; double all = Double.NaN;
        for (double v : c) all = plus(all, v);
        return Double.isNaN(all) || Double.isNaN(c[3]) ? -1 : (int) all;
    }

    /** Totals by use (Wh). Compared with the stock energy tab */
    public String report() { return "motor " + Math.round(motor) + " regen " + Math.round(regen) + " climate " + Math.round(climate) + " electronics " + Math.round(elec) + " battery care " + Math.round(battery) + " Wh, lost on the way " + Math.round(lost()) + " Wh (" + percent(loss.part) + ") and by time " + Math.round(ON * driving) + " Wh, battery heard " + Math.round(heard) + " Wh for " + Math.round(same) + ", in P " + Math.round(heardP) + " for " + Math.round(sameP) + ", so " + Math.round(more()) + " more" + (warm > 0 ? ", before the ignition " + Math.round(warm) + " Wh" : ""); }
    static String percent(double part) { return Math.round(part * 1000) / 10.0 + "%"; }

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
