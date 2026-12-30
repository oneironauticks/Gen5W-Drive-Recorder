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

    /** The first n points of p (5 values each). hide = leave out everything within HIDE m of the start and the destination, also where the route comes past them again on the way. A new part begins after each gap. */
    static void write(Writer w, long start, int[] p, int n, boolean hide) throws IOException {
        SimpleDateFormat utc = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US), name = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        utc.setTimeZone(TimeZone.getTimeZone("UTC"));
        w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"gen5w drive\" xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><name>" + name.format(new Date(start)) + "</name><trkseg>\n");
        StringBuilder s = new StringBuilder();       // a long drive has more than a hundred thousand points. String.format is too slow to call that often
        int last = -1;                               // the point written before
        for (int i = 0; i < n; i += POINT) {
            if (hide && ends(p, n, i, i)) continue;
            s.setLength(0);
            if (last >= 0 && (last != i - POINT || hide && ends(p, n, last, i))) s.append("</trkseg><trkseg>\n");
            last = i;
            fixed(s.append("<trkpt lat=\""), p[i + 1], 1000000); fixed(s.append("\" lon=\""), p[i + 2], 1000000); s.append("\">");
            if (p[i + 3] != NO_ALT) fixed(s.append("<ele>"), p[i + 3], 10).append("</ele>");
            w.write(s.append("<time>").append(utc.format(new Date(start + p[i] * 1000L))).append("</time></trkpt>\n").toString());
        }
        w.write("</trkseg></trk></gpx>\n");
    }

    private static boolean ends(int[] p, int n, int i, int k) { return near(p[i + 1], p[i + 2], p[k + 1], p[k + 2], p[1], p[2]) || near(p[i + 1], p[i + 2], p[k + 1], p[k + 2], p[n - POINT + 1], p[n - POINT + 2]); }
    /** Does the straight line from a to b come within HIDE m of c? (latitude and longitude in millionths of a degree) */
    static boolean near(int aLat, int aLon, int bLat, int bLon, int cLat, int cLon) {
        double k = Math.cos(Math.toRadians(cLat / 1e6)), x = (aLon - (double) cLon) * k, y = aLat - (double) cLat, dx = (bLon - (double) aLon) * k, dy = bLat - (double) aLat, l = dx * dx + dy * dy, u = l == 0 ? 0 : Math.max(0, Math.min(1, -(x * dx + y * dy) / l));
        return Math.hypot(x + u * dx, y + u * dy) * 0.111195 < HIDE;
    }

    /** v / unit as a decimal. unit = a power of 10 */
    static StringBuilder fixed(StringBuilder s, int v, int unit) {
        if (v < 0) s.append('-');
        long a = Math.abs((long) v);
        s.append(a / unit).append('.');
        for (int u = unit / 10; u > 0; u /= 10) s.append((char) ('0' + a / u % 10));
        return s;
    }
}
