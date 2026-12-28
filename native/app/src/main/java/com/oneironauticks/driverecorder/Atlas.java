package com.oneironauticks.driverecorder;

import org.json.JSONArray;
import org.json.JSONObject;

/** One state of the maps: what MapUpdate sent, unpacked on the map thread. It never changes after that, so the screen thread only reads. */
final class Atlas {
    /** One map: the version here (date, size, when and from where it came, the version before), the version on the server (newDate, when it was checked), size of an unfinished download */
    static final class One {
        final String id, name; final boolean have, fresh, usb; final long date, size, at, prev, newDate, checked, part; final int mb;
        One(JSONObject o) {
            id = o.optString("id"); name = o.optString("name"); have = o.has("date"); fresh = o.optBoolean("fresh"); usb = !o.optString("from").equals("wifi");
            date = o.optLong("date"); size = o.optLong("size"); at = o.optLong("at"); prev = o.optLong("prev"); newDate = o.optLong("newDate"); checked = o.optLong("checked"); part = o.optLong("part"); mb = o.optInt("mb");
        }
    }
    /** The map of this place. With an empty id the country is unknown (problem "") or not on the list ("place") */
    final One here; final One[] choices, others;
    final boolean wifi, metered, usb, placed; final String state, problem; final long done, total, lack; final double lat, lon;

    Atlas(JSONObject o) {
        here = new One(o); choices = all(o.optJSONArray("choices")); others = all(o.optJSONArray("others"));
        wifi = o.optBoolean("wifi"); metered = o.optBoolean("metered"); usb = o.optBoolean("usb"); state = o.optString("state"); problem = o.optString("problem"); done = o.optLong("done"); total = o.optLong("total"); lack = o.optLong("lack");
        placed = o.has("lat"); lat = o.optDouble("lat") / 1e6; lon = o.optDouble("lon") / 1e6;
    }
    private static One[] all(JSONArray a) { One[] l = new One[a == null ? 0 : a.length()]; for (int i = 0; i < l.length; i++) l[i] = new One(a.optJSONObject(i)); return l; }

    boolean known() { return !here.id.isEmpty(); }
    boolean is(String... states) { for (String s : states) if (state.equals(s)) return true; return false; }
    /** A reason for the dot on the menu: a map here has a new version, or a download is running */
    boolean news() { boolean n = here.have && here.fresh || is("downloading"); for (One o : others) n |= o.fresh; return n; }
    /** When this changes, the map file is opened again */
    String file() { return here.id + "/" + here.date; }
}
