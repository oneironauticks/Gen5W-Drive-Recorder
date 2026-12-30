package com.oneironauticks.driverecorder;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/**
 * What the instrument cluster is told about the route: the turn and how far it is, the road, the lanes, the turn after it and the arrival.
 * It comes from the car's system log. The stock service writes down each message it sends to the cluster, whoever is guiding: the stock map, Android Auto, CarPlay or a turn-by-turn package.
 * A message that is damaged or looks different is left out: no guidance is better than a wrong one. The numbers stay as they were sent.
 * The name of the road is only held here while it is needed. It never goes into a log or a file.
 */
final class Cluster {
    static final String OFF = "{\"on\":false}";
    private static final String SENT = "send_data: c => m : ";
    private static final int LOGGED = 64;                // bytes of a message in the log. Names and lanes can be longer, and are cut there
    private static final int SILENT = 30;                // x 100 m driven without a word about the turn. Standing does not count: some phones say nothing then, for minutes
    private static final int MORE = 30;                  // m. If the way to the turn grows by more than this, it is another turn
    private static final String[] UNITS = { "m", "km", "mi", "ft", "yd" }; private static final double[] METERS = { 1, 1000, 1609.344, .3048, .9144 };
    private static final int[] TO = { 0, 0, 45, 90, 135, -180, -135, -90, -45 };         // degrees of the arrows on a lane, 1 to 8

    private final int[] b = new int[LOGGED]; private int n;      // the message being read
    private boolean on, word, fresh; private int code, angle, next, arrive = -1, left = -1, at, way;
    private String far = "", unit = "", road = "", lanes = "", rest = "", restUnit = "";
    private final Set<Integer> known = new HashSet<>(); private String news = "";

    /** One line of the log. true if it was about the route */
    boolean line(String s) {
        int i = s.indexOf(SENT) + SENT.length(), x = 0; boolean text = s.startsWith("4d 80 4d", i + 6);
        if (i < SENT.length() || !text && !s.startsWith("0d 01 0d", i + 6)) return false;
        for (n = 0; i + 1 < s.length() && n < LOGGED; i += 3) {
            int v = Character.digit(s.charAt(i), 16) << 4 | Character.digit(s.charAt(i + 1), 16);
            if (v < 0 || i + 2 < s.length() && s.charAt(i + 2) != ' ') return damaged();
            x ^= b[n++] = v;
        }
        int whole = n < 9 ? 0 : 8 + (b[6] << 8 | b[7]);
        if (whole == 0 || b[0] != 0xff || (n == whole ? x != 0 : !text || n < LOGGED || n > whole)) return damaged();
        first(-1, "messages to the cluster");
        if (text) return n > 9 && text(n == whole ? n - 1 : n, n < whole);
        if (b[5] == 4 && n == 17) return turn();
        if (b[5] == 3 && n == 18) return trip();
        if (b[5] == 2 && n == 18 && (b[12] << 8 | b[13]) % 0xffff != 0) first(-2, "distance to the turn after " + far(b[12] << 8 | b[13], b[11]) + ", to this one " + far(b[9] << 8 | b[10], b[8]));       // from the car or from this turn? Not shown until that is known
        return false;
    }
    private boolean damaged() { first(-3, "a damaged message"); return false; }

    private boolean turn() {
        int c = b[8], a = b[11] * 15 / 2, m;
        if (c == 0 || c == 1 || c == 8) { if (on) say("ended"); over(); return true; }
        if (b[11] > 48) return damaged();
        if (!on) say("started");
        first(c, "turn " + Integer.toHexString(c));
        far = far(b[12] << 8 | b[13], b[14] & 0xf0 | b[15] & 15); unit = far.isEmpty() ? "" : UNITS[b[14] >> 4]; m = far.isEmpty() ? -1 : (int) (Double.parseDouble(far) * METERS[b[14] >> 4]);
        fresh |= !on || c != code || a != angle || m > way + MORE; on = word = true; code = c; angle = a; way = m;
        return true;
    }
    private boolean trip() {
        int kind = b[12], way = b[13] << 8 | b[14];
        if (kind == 3 && way == 0xffff) return false;            // the stock map says this all the time while it does not guide itself
        rest = far(way, b[8]); restUnit = rest.isEmpty() ? "" : UNITS[b[8] >> 4];
        arrive = kind == 1 && b[9] < 24 && b[10] < 60 ? b[9] * 60 + b[10] : -1; left = kind == 2 && b[10] < 60 ? b[9] * 60 + b[10] : -1;         // the hour is 0 to 23, also where the cluster shows 1 to 12
        first(0x100 + kind, "time of kind " + kind + (rest.isEmpty() ? "" : " and way left")); return true;
    }
    /** form = the unit, and the tenths in the last digit */
    private static String far(int whole, int form) {
        int u = form >> 4, tenth = form & 15;
        return whole == 0xffff || u >= UNITS.length ? "" : whole + ((u == 1 || u == 2) && tenth < 10 ? "." + tenth : "");
    }
    private boolean text(int end, boolean cut) {
        switch (b[8]) {
            case 0xf0: first(0x200, "a road name"); String name = name(end, cut); fresh |= !name.equals(road); road = name; return true;
            case 0xf1: lanes = lanes(end); return true;
            case 0xf2: int then = b[9] > 1 && end > 11 ? b[11] : 0; fresh |= then != next; next = then; if (next != 0) first(0x300 + next, "then " + Integer.toHexString(next)); return true;
            default: return false;                               // the destination and others: not looked at
        }
    }
    private String name(int end, boolean cut) {
        StringBuilder s = new StringBuilder(); int i = 9;
        for (; i + 1 < end && (b[i] | b[i + 1]) != 0; i += 2) s.append((char) (b[i] | b[i + 1] << 8));
        return s.toString().trim() + (cut && i + 1 >= end ? "…" : "");
    }
    /** From the left, each with 1 if it is one to take and the directions of its arrows. Empty if there are more than the log holds, or anything unknown is among them */
    private String lanes(int end) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < b[9]; i++) {
            int a = 27 + 3 * i;
            if (a + 3 > end || b[11 + i] < 1 || b[11 + i] > 2 || Math.max(b[a], Math.max(b[a + 1], b[a + 2])) >= TO.length) { first(0x400, "lanes that cannot be read, " + b[9]); return ""; }
            s.append(i == 0 ? "[" : ",[").append(b[11 + i] - 1);
            for (int k = a; k < a + 3; k++) if (b[k] > 0) s.append(',').append(TO[b[k]]);
            s.append(']');
        }
        if (s.length() > 0) first(0x401, "lanes");
        return s.toString();
    }

    /** With every look at the log: whether the car went on for long without a word about the turn. Some guidance stops without saying so. odometer in steps of 100 m, 0 if unknown */
    void drove(int odometer) {
        if (word || at == 0) { at = odometer; word = false; }
        else if (on && odometer - at >= SILENT) { say("closed, " + (odometer - at) / 10 + " km without a word"); over(); }
    }
    void over() { on = false; far = unit = road = lanes = rest = restUnit = ""; next = 0; arrive = left = -1; }

    /** Whether there is guidance now */
    boolean on() { return on; }
    /** Once for every new turn: another picture, another road, another turn after it, or suddenly a longer way */
    boolean fresh() { boolean f = fresh; fresh = false; return f; }

    /** For the screen (Turn). more = the turns after this one, if a package tells them */
    String now(Ahead more) {
        String u = unit.isEmpty() ? restUnit : unit, then = more == null ? null : more.then(code, u.equals("mi") || u.equals("ft") || u.equals("yd")); if (then == null && next != 0) then = "{\"code\":" + next + "}";
        return !on ? OFF : "{\"on\":true,\"code\":" + code + ",\"angle\":" + angle + (far.isEmpty() ? "" : ",\"far\":\"" + far + "\",\"unit\":\"" + unit + "\"") + (road.isEmpty() ? "" : ",\"road\":" + JSONObject.quote(road))
                + (lanes.isEmpty() ? "" : ",\"lanes\":[" + lanes + "]") + (then == null ? "" : ",\"then\":" + then) + (rest.isEmpty() ? "" : ",\"rest\":\"" + rest + "\",\"restUnit\":\"" + restUnit + "\"")
                + (arrive < 0 ? "" : ",\"arrive\":" + arrive) + (left < 0 ? "" : ",\"left\":" + left) + "}";
    }
    /** For the log, since the last call: when guidance started and ended, and what came for the first time. Numbers and kinds only, no names. null if there is nothing */
    String news() { String s = news; news = ""; return s.isEmpty() ? null : s; }
    private void say(String s) { news += (news.isEmpty() ? "" : ", ") + s; }
    private void first(int what, String s) { if (known.add(what)) say(s); }
}
