package com.oneironauticks.driverecorder;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the instrument cluster is told about the route: the turn and how far it is, the road, the lanes, the turn after it and the arrival.
 * It comes from the car's system log. The stock service writes down each message it sends to the cluster, whoever is guiding: the stock map, Android Auto, CarPlay or a turn-by-turn package.
 * A message that is damaged or looks different is left out: no guidance is better than a wrong one. The numbers stay as they were sent.
 * The name of the road is only held here while it is needed. It never goes into a log or a file.
 * If limits is on: also the speed limit of the road and the camera ahead, which the stock map tells the cluster with and without a route. How far the camera is does not go to the cluster, only into that map's own log.
 */
final class Cluster {
    static final String OFF = "{\"on\":false}", FREE = "{}";
    /** Two more kinds of camera (limit). The cluster only hears of a speed camera, the stock map's own log says what it is: the average speed is checked from there on, and the car is in such a section */
    static final int SECTION = 16, INSIDE = 17;
    /** The stock map's own line about the camera ahead: its kind, its limit and the way left in m */
    private static final Pattern CAMERA = Pattern.compile("updateAlertMainCameraInfo : type\\[(\\d{1,6})\\] cameraType\\[(\\d{1,6})\\] speedLimit\\[(\\d{1,6})\\] remainDist\\[(\\d{1,6})\\]");
    private static final String SENT = "send_data: c => m : ";
    private static final int LOGGED = 64;                // bytes of a message in the log. Names and lanes can be longer, and are cut there
    private static final int SILENT = 30;                // x 100 m driven without a word about the turn. Standing does not count: some phones say nothing then, for minutes
    private static final int MORE = 30;                  // m. If the way to the turn grows by more than this, it is another turn
    private static final int FAR = 2000, NEAR = 50, STALE_MS = 3000;       // m: farther than FAR a camera is not ahead yet, closer than NEAR it can be the one just passed. How long a word about it counts while driving
    private static final String[] UNITS = { "m", "km", "mi", "ft", "yd" }; private static final double[] METERS = { 1, 1000, 1609.344, .3048, .9144 };
    private static final int NOT = 1;
    /** Where the arrows on a lane point, by their number (degrees). 1 to 8 stand alone. The others share a lane with one or two more, and the same direction has several numbers there. NOT = never seen */
    private static final int[] TO = { NOT, 0, 45, 90, 135, -180, -135, -90, -45, 0, -180, -135, -90, -45, -90, -45, 0, 135, 90, 45, NOT, 45, 0, NOT, 90, 135, -180, -135, -90, NOT, -45, -90, 90, 45 };

    private final int[] b = new int[LOGGED]; private int n;      // the message being read
    private boolean on, word, fresh; private int code, angle, next, arrive = -1, left = -1, at, way;
    private String far = "", unit = "", road = "", lanes = "", rest = "", restUnit = "";
    private final Set<Integer> known = new HashSet<>(); private String news = "";
    boolean limits;                                      // only where these signals have been seen on the road (Recorder.guidance)
    private int limit, camera, section, off, from, steps; private boolean fast, heard; private long heardAt;        // section = SECTION, INSIDE or 0. off, from = m to the camera, inside a section to its end, now and when it was first told. steps = how often that got shorter
    private int seen, gone; private long goneAt;         // the camera at the last look, the one that was passed last, and when
    private final Set<String> kinds = new HashSet<>(); private int marks = 300;      // lines about limits and cameras that may still go into the log

    /** One line of the log. true if it was about the route */
    boolean line(String s) {
        int i = s.indexOf(SENT) + SENT.length(), x = 0; boolean text = s.startsWith("4d 80 4d", i + 6);
        if (i < SENT.length() || !text && !s.startsWith("0d 01 0d", i + 6)) { if (limits && s.contains("updateAlertMainCameraInfo")) stock(s); return false; }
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
        if (b[5] == 1 && n == 25 && limits) sign();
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
    /**
     * From the left, each as Turn.lanes has it. Two bits of a lane's byte say how an arrow is drawn: 1 white, 2 blue, which is the one to take, 3 gray, 0 not at all. A lane without any arrow keeps its place.
     * Empty if there are more than the log holds, or anything unknown is among them
     */
    private String lanes(int end) {
        StringBuilder s = new StringBuilder(); boolean any = false;
        for (int i = 0; i < b[9]; i++) {
            int take = 0, n = 0, looks = b[11 + i]; StringBuilder to = new StringBuilder();
            if (30 + 3 * i > end || looks > 63) return odd(end);
            for (int k = 27 + 3 * i; k < 30 + 3 * i; k++, looks >>= 2) {
                if (b[k] == 0 || (looks & 3) == 0) continue;
                if (b[k] >= TO.length || TO[b[k]] == NOT) return odd(end);
                if ((looks & 3) == 2) take |= 1 << n;
                to.append(',').append(TO[b[k]]); n++;
            }
            s.append(i == 0 ? "[" : ",[").append(take).append(to).append(']'); any |= n > 0;
        }
        if (!any) return "";
        first(0x401, "lanes");
        return s.toString();
    }
    /** Written down once for each number of lanes, as they came, to find out what they mean. There are no names in them */
    private String odd(int end) { StringBuilder s = new StringBuilder("lanes that cannot be read, ").append(b[9]).append(':'); for (int i = 10; i < end; i++) s.append(' ').append(Integer.toHexString(b[i])); first(0x500 + b[9], s.toString()); return ""; }

    /** The speed limit, 0 if unknown, and the kind of the camera ahead. Sent when something in it changes. 9 = no camera, 0 = nothing known yet */
    private void sign() {
        int kind = (b[19] & 15) < 9 ? b[19] & 15 : 0; StringBuilder s = new StringBuilder(); for (int i = 8; i < 24; i++) if (i != 16 && i != 17) s.append(' ').append(Integer.toHexString(b[i]));
        if (kinds.add(s.toString())) mark("limit signal" + s);        // what the other values in it mean is not known
        if (kind != camera) mark(kind == 0 ? "camera " + camera + " passed" : "camera " + kind + " ahead, limit " + b[17]);
        limit = b[17] > 150 ? 0 : b[17]; camera = kind; fast = (b[9] >> 2 & 3) == 1; if (kind == 0) { passed(); section = 0; }
    }
    /** One word of the stock map about the way to its camera. A few meters more are still the same one: the position jitters. Inside a section it tells of the other cameras there as well, once they are near, and then of its end again */
    private void stock(String s) {
        Matcher m = CAMERA.matcher(s); if (!m.find()) { if (kinds.add("")) mark("the stock map tells of a camera in words that cannot be read"); return; }
        String kind = m.group(1) + " " + m.group(2) + " " + m.group(3); int way = Integer.parseInt(m.group(4)), type = Integer.parseInt(m.group(2)), is = type == 120 ? SECTION : type == 1 ? INSIDE : 0;
        if (kinds.add(kind)) mark("the stock map tells of a camera " + kind + " in " + way + " m");
        if (way > off + 30 || is != section) { passed(); from = way; } else if (way < off) steps++;
        off = way; section = is; heard = true;
    }
    private void passed() { if (steps > 0) mark("the way to a camera went from " + from + " to " + off + " m in " + steps + " steps"); steps = 0; }
    private void mark(String s) { if (marks-- > 0) say(s); }

    /** With every look at the log: whether the car went on for long without a word about the turn. Some guidance stops without saying so. odometer in steps of 100 m, 0 if unknown */
    void drove(int odometer) {
        if (word || at == 0) { at = odometer; word = false; }
        else if (on && odometer - at >= SILENT) { say("closed, " + (odometer - at) / 10 + " km without a word"); over(); }
    }
    /** The log has ended: nothing is known any more */
    void lost() { over(); limit = camera = section = off = steps = seen = gone = 0; fast = false; }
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
    /** The speed limit and the camera ahead, for the screen (Live). The way to the camera only while it keeps getting shorter: without a new word it is not true for long, except while standing. now in ms */
    String limit(long now, boolean moving) {
        if (heard || !moving && now - heardAt < STALE_MS) heardAt = now; heard = false;
        if (camera == 0 && seen > 0) { gone = seen; goneAt = now; } seen = camera;
        int c = camera == gone && off < NEAR && now - goneAt < STALE_MS ? 0 : camera;       // the position on the stock map can jump back a little: then the camera just passed is ahead again for half a second
        if (c > 0 && section > 0) c = section;
        return limit == 0 && c == 0 && !fast ? FREE : "{\"limit\":" + limit + ",\"camera\":" + c + ",\"fast\":" + fast + (c > 0 && steps > 1 && off > 0 && (off <= FAR || c == INSIDE) && now - heardAt < STALE_MS ? ",\"far\":" + Ahead.way(off, false) : "") + "}";
    }
    /** For the log, since the last call: when guidance started and ended, and what came for the first time. Numbers and kinds only, no names. null if there is nothing */
    String news() { String s = news; news = ""; return s.isEmpty() ? null : s; }
    private void say(String s) { news += (news.isEmpty() ? "" : ", ") + s; }
    private void first(int what, String s) { if (known.add(what)) say(s); }
}
