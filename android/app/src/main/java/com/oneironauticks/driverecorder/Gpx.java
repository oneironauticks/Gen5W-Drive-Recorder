package com.oneironauticks.driverecorder;

import java.io.IOException;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Writes the route as GPX 1.1. Does not depend on Android. A point has the same layout as Store.POINT. */
final class Gpx {
    static final int POINT = 5, NO_ALT = Integer.MIN_VALUE;
    static final double HIDE = 500;          // same distance as the cut in the shared photo

    /** The first n points of p (5 values each). hide = leave out what lies within HIDE m of the start and the destination. */
    static void write(Writer w, long start, int[] p, int n, boolean hide) throws IOException {
        SimpleDateFormat utc = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US), name = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        utc.setTimeZone(TimeZone.getTimeZone("UTC"));
        int from = 0, to = n;
        if (hide) {
            while (from < to && ends(p, n, from)) from += POINT;
            while (to > from && ends(p, n, to - POINT)) to -= POINT;
        }
        w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"gen5w drive\" xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><name>" + name.format(new Date(start)) + "</name><trkseg>\n");
        StringBuilder s = new StringBuilder();       // a long drive has more than a hundred thousand points. String.format is too slow to call that often
        for (int i = from; i < to; i += POINT) {
            s.setLength(0);
            fixed(s.append("<trkpt lat=\""), p[i + 1], 1000000); fixed(s.append("\" lon=\""), p[i + 2], 1000000); s.append("\">");
            if (p[i + 3] != NO_ALT) fixed(s.append("<ele>"), p[i + 3], 10).append("</ele>");
            w.write(s.append("<time>").append(utc.format(new Date(start + p[i] * 1000L))).append("</time></trkpt>\n").toString());
        }
        w.write("</trkseg></trk></gpx>\n");
    }

    private static boolean ends(int[] p, int n, int i) { return near(p, i, 0) || near(p, i, n - POINT); }
    private static boolean near(int[] p, int i, int k) { return Math.hypot(p[i + 1] - p[k + 1], (p[i + 2] - (double) p[k + 2]) * Math.cos(Math.toRadians(p[k + 1] / 1e6))) * 0.111195 < HIDE; }

    /** v / unit as a decimal. unit = a power of 10 */
    static StringBuilder fixed(StringBuilder s, int v, int unit) {
        if (v < 0) s.append('-');
        long a = Math.abs((long) v);
        s.append(a / unit).append('.');
        for (int u = unit / 10; u > 0; u /= 10) s.append((char) ('0' + a / u % 10));
        return s;
    }
}
