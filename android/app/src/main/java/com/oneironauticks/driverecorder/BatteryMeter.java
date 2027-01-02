package com.oneironauticks.driverecorder;

import java.io.IOException;
import java.io.InputStream;

/**
 * The energy that leaves the battery, added up from its voltage and current. Does not depend on Android. BatteryService runs it in a process of its own.
 *
 * The stock CAN daemon (hscand) hands every listener on its socket the same frames. This is one more listener. It sends nothing, and reads three messages out of the stream:
 * 0x2D: current = bytes 0 and 1, signed, 0.1 A, and charge = byte 7, 0.5 %   0x29: voltage = bytes 5 and 6, 0.1 V   0x37: total output = bytes 6 and 7, 0.1 kWh (no. 88 of EnergyMeter)
 * A frame is FF, five bytes, the length of the rest (2 bytes, high first), C7, how many messages there are (2 bytes, low first), and for each message its number (2 bytes, high first), length and data. Values in the data are low byte first.
 * The last byte of a frame is a checksum. The daemon passes on only frames where it is right.
 *
 * The daemon waits for a listener that does not take its frames, and the stock services wait along. So everything that has arrived is taken 50 times a second, and a listener that falls behind leaves.
 */
abstract class BatteryMeter implements Runnable {
    /** Places in the numbers it tells. ID = the count that WH belongs to: it starts anew after a gap, and only the difference between two sums of the same count means something. WH has the sign the car gives the current */
    static final int ID = 0, WH = 1, VOLTS = 2, AMPS = 3, SOC = 4, TOTAL = 5, TIMES = 6, LONGEST = 7, SECONDS = 8, FRAMES = 9, WAITED = 10;
    private static final int FRAME = 264, BEHIND = 64 * FRAME;                // bytes. The socket holds about 130 frames, 0.3 seconds or more: at half of that it leaves
    private static final long LOOK = 20, TELL = 500, SILENT = 10000, REST = 60000;        // ms. SILENT = without a current for this long there is nothing to stay for
    private static final long GAP = 3000;                                     // ms. Without a new current or voltage for longer than this, nobody knows what was used in between
    private static final int TRIES = 3;                                       // in one drive

    /** Joins the listeners. Closing the stream leaves them again. null = this car has no stream to join */
    abstract InputStream join() throws IOException;
    /** now = the numbers so far, twice a second while it listens. null = it has left. news = a line for the log, or null. Both null = it will not join again in this drive */
    abstract void tell(double[] now, String news);
    /** ms, never going back */
    abstract long clock();
    abstract void nap(long ms) throws InterruptedException;

    private final byte[] buf = new byte[BEHIND + FRAME];
    private int have;
    private long id, at, voltsAt, begun, times, longest, frames, waited;
    private double wh, watts, volts = Double.NaN, amps = Double.NaN, soc = Double.NaN, total = Double.NaN;

    @Override public void run() {
        try {
            for (int i = 0; i < TRIES; i++) {
                if (i > 0) nap(REST);
                String why;
                try (InputStream in = join()) { if (in == null) break; why = listen(in); } catch (IOException | RuntimeException e) { why = e.toString(); }
                tell(null, "not listening: " + why);
            }
            tell(null, null);
        } catch (InterruptedException e) { /* no longer needed */ }
    }

    /** Takes frames until something ends it, and returns what that was */
    private String listen(InputStream in) throws IOException, InterruptedException {
        have = 0; id = at = voltsAt = times = longest = frames = waited = 0; wh = 0;
        long told = begun = clock();
        tell(numbers(), "listening");
        while (true) {
            int n = in.available(); long ms = clock();
            waited = Math.max(waited, n / FRAME);
            if (n > BEHIND) return "fell behind, " + n / FRAME + " frames waiting";
            if (n > 0) { n = in.read(buf, have, Math.min(n, buf.length - have)); if (n < 0) return "closed"; have += n; take(ms); }
            if (ms - Math.max(begun, at) > SILENT) return "no current, " + frames + " frames in all";
            if (ms - told >= TELL) { told = ms; tell(numbers(), null); }
            nap(LOOK);
        }
    }

    private double[] numbers() { return new double[] { id, wh, volts, amps, soc, total, times, longest, (clock() - begun) / 1000.0, frames, waited }; }

    /** The whole frames in buf. The rest of one that is still coming stays for the next time */
    private void take(long ms) {
        int i = 0;
        while (have - i >= FRAME) {
            if (buf[i] != (byte) 0xFF || 8 + high(i + 6) != FRAME) { i++; continue; }
            frames++; messages(i + 8, i + FRAME - 1, ms); i += FRAME;
        }
        have -= i; System.arraycopy(buf, i, buf, 0, have);
    }

    private void messages(int i, int end, long ms) {
        if (buf[i] != (byte) 0xC7) return;                                    // something other than values of the car
        int n = low(i + 1); i += 3;
        for (; n > 0 && i + 3 <= end; n--) {
            int number = high(i), size = buf[i + 2] & 255; i += 3;
            if (i + size > end) return;
            if (size == 8 && number == 0x29) { double v = low(i + 5) / 10.0; if (v > 100 && v < 1000) { volts = v; voltsAt = ms; } }
            else if (size == 8 && number == 0x2D) { soc = (buf[i + 7] & 255) / 2.0; current((short) low(i) / 10.0, ms); }
            else if (size == 8 && number == 0x37) total = low(i + 6) / 10.0;
            i += size;
        }
    }

    /** One reading of the current. The power is taken to go in a straight line from the one before to this one */
    private void current(double a, long ms) {
        if (Math.abs(a) > 1000 || voltsAt == 0 || ms - voltsAt > GAP) return;
        double w = volts * a;
        if (id == 0 || ms - at > GAP) { id = ms; wh = 0; } else wh += (watts + w) / 2 * (ms - at) / 3600000;
        if (at != 0) longest = Math.max(longest, ms - at);
        amps = a; watts = w; at = ms; times++;
    }

    private int high(int i) { return (buf[i] & 255) << 8 | buf[i + 1] & 255; }
    private int low(int i) { return (buf[i + 1] & 255) << 8 | buf[i] & 255; }
}
