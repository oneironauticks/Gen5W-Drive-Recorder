package com.oneironauticks.driverecorder;

import org.json.JSONObject;

/**
 * The turns after the one on the cluster, told by the package that guides. The cluster itself only gets the kind of the next one, not the way to it.
 * The app asks with the broadcast ASK, and a package that knows more answers with TURNS (Recorder.guidance). A package answers only while it is the one that tells the cluster where to go. In the answer:
 * code = int[], the pictures as they are sent to the cluster, beginning with the turn it shows now. meters = int[], how far each turn is from the one before it, -1 if unknown; the first is not used. road = String[], where each turn leads, may be missing.
 * The turn itself is always the one the cluster was told: an answer about another one is not used, and without an answer the box shows what it showed before.
 * The wiki page "Guidance" has this for the authors of packages. Changing it breaks their packages.
 */
final class Ahead {
    static final String ASK = "com.oneironauticks.driverecorder.ASK_TURNS", TURNS = "com.oneironauticks.driverecorder.TURNS";
    static final String NEEDS = "android.permission.DEVICE_POWER";        // what the one who answers must hold. Android gives it only to the car's own programs, so no other app can put a turn on the screen
    private static final int NEAR = 500, NAME = 80;              // m between two turns: farther apart, the second one needs no row of its own yet, and the box stays small. Longer names do not fit on the screen anyway
    private final int[] code, meters; private final String[] road;
    private Ahead(int[] code, int[] meters, String[] road) { this.code = code; this.meters = meters; this.road = road; }

    /** null if it cannot be read */
    static Ahead of(int[] code, int[] meters, String[] road) {
        return code == null || code.length == 0 || meters == null || meters.length != code.length || road != null && road.length != code.length ? null : new Ahead(code.clone(), meters.clone(), road == null ? null : road.clone());
    }

    /** The turn after the one with the picture now, for the screen (Turn). null if there is none, or if this is about another turn. How far it is and its road only if it follows closely, otherwise the picture alone, as from the cluster. The same units as on the cluster */
    String then(int now, boolean miles) {
        if (code.length < 2 || code[0] != now || code[1] <= 0 || code[1] > 255) return null;
        int m = meters[1]; if (m <= 0 || m > NEAR) return "{\"code\":" + code[1] + "}";
        String name = road == null || road[1] == null ? "" : road[1].trim();
        return "{\"code\":" + code[1] + ",\"far\":" + way(m, miles) + (name.isEmpty() ? "" : ",\"road\":" + JSONObject.quote(name.length() > NAME ? name.substring(0, NAME) : name)) + "}";
    }
    /** "300","unit":"m". From 10 km on without the tenths */
    static String way(int m, boolean miles) { return miles ? m < 290 ? whole(m * 3.28084, "ft") : tenth(m / 1609.344, "mi") : m < 1000 ? whole(m, "m") : m < 9950 ? tenth(m / 1000.0, "km") : whole(m / 1000.0, "km"); }
    private static String whole(double v, String unit) { return "\"" + Math.round(v) + "\",\"unit\":\"" + unit + "\""; }
    private static String tenth(double v, String unit) { long k = Math.round(v * 10); return "\"" + k / 10 + "." + k % 10 + "\",\"unit\":\"" + unit + "\""; }
}
