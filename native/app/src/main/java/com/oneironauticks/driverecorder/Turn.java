package com.oneironauticks.driverecorder;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What the guidance on the cluster says now, whoever is guiding: the stock map, Android Auto, CarPlay or a module.
 * Only what came is here, and the numbers are the ones the cluster shows. Nothing is worked out or filled in.
 */
final class Turn {
    /** null if the code is not known */
    final Arrow arrow;
    /** "300" "m", "1.2" "km". Empty without a distance */
    final String far, unit;
    /** The road, or what else was sent in its place. Empty without it */
    final String road;
    /** From the left, each { which of its arrows to take, 1, 2 and 4 added up, then where they point in degrees }. Only the first number if nothing is drawn on it. null without them */
    final int[][] lanes;
    /** The turn after this one, with an arrow and a distance. null without it */
    final Turn then;
    /** The way left to the destination like far, and the time: arrive = minutes since midnight, left = minutes to go. Empty and -1 without them */
    final String rest, restUnit; final int arrive, left;
    /** Everything in one text, to see whether something changed / only what the arrows and lanes are drawn from */
    final String all, look;

    /** null while nobody guides, and if nothing came that could be shown */
    static Turn of(JSONObject o) { Turn t = o.optBoolean("on") ? new Turn(o) : null; return t == null || t.arrow == null && t.far.isEmpty() && t.road.isEmpty() ? null : t; }
    private Turn(JSONObject o) {
        int code = o.optInt("code", -1), angle = o.optInt("angle"); JSONArray a = o.optJSONArray("lanes"); JSONObject next = o.optJSONObject("then");
        arrow = Arrow.of(code, angle); far = o.optString("far"); unit = o.optString("unit"); road = o.optString("road").trim();
        lanes = a == null || a.length() == 0 ? null : new int[a.length()][];
        for (int i = 0; lanes != null && i < lanes.length; i++) { JSONArray one = a.optJSONArray(i); lanes[i] = new int[one == null ? 1 : Math.max(1, one.length())]; for (int k = 0; one != null && k < one.length(); k++) lanes[i][k] = one.optInt(k); }
        then = next == null ? null : new Turn(next);
        rest = o.optString("rest"); restUnit = o.optString("restUnit"); arrive = o.optInt("arrive", -1); left = o.optInt("left", -1);
        all = o.toString(); look = code + "/" + angle + "/" + a + "/" + (then == null ? "" : then.look);
    }
}
