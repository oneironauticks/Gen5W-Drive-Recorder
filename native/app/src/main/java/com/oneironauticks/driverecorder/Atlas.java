package com.oneironauticks.driverecorder;

import org.json.JSONArray;
import org.json.JSONObject;

/** One state of the maps: what MapUpdate sent, unpacked on the map thread. It never changes after that, so the screen thread only reads. */
final class Atlas {
    /** One map: the version here (date, size, when and from where it came, the version before), the version on the server (newDate, when it was checked), size of an unfinished download. For a stored one also what deleting it frees (bytes), its storage (in) and whether we are inside it (near) */
    static final class One {
        final String id, name, in; final boolean have, fresh, usb, near; final long date, size, at, prev, newDate, checked, part, bytes; final int mb;
        One(JSONObject o) {
            id = o.optString("id"); name = o.optString("name"); have = o.has("date"); fresh = o.optBoolean("fresh"); usb = !o.optString("from").equals("wifi");
            date = o.optLong("date"); size = o.optLong("size"); at = o.optLong("at"); prev = o.optLong("prev"); newDate = o.optLong("newDate"); checked = o.optLong("checked"); part = o.optLong("part"); mb = o.optInt("mb");
            bytes = o.optLong("bytes"); in = o.optString("in"); near = o.optBoolean("near");
        }
    }
    /** One place where maps are stored (bytes): free, the whole size, what our maps take, how large one more map may be */
    static final class Storage {
        final String name; final long free, total, maps, spare;
        Storage(JSONObject o) { name = o.optString("name"); free = o.optLong("free"); total = o.optLong("total"); maps = o.optLong("maps"); spare = o.optLong("spare"); }
    }
    /** The map of this place. With an empty id the country is unknown (problem "") or not on the list ("place") */
    final One here; final One[] choices;
    /** Everything that takes up space, the map of this place included */
    final One[] held; final Storage[] storages;
    /** into = the storage chosen for new maps, "" for the one with more room. other = with the problem "space", the other storage if the map fits there */
    final String into, other;
    final boolean wifi, metered, usb, placed; final String state, problem; final long done, total, lack; final double lat, lon;

    Atlas(JSONObject o) {
        here = new One(o); choices = all(o.optJSONArray("choices")); held = all(o.optJSONArray("held"));
        JSONArray k = o.optJSONArray("storages"); storages = new Storage[k == null ? 0 : k.length()]; for (int i = 0; i < storages.length; i++) storages[i] = new Storage(k.optJSONObject(i));
        into = o.optString("into"); other = o.optString("other"); wifi = o.optBoolean("wifi"); metered = o.optBoolean("metered"); usb = o.optBoolean("usb"); state = o.optString("state"); problem = o.optString("problem"); done = o.optLong("done"); total = o.optLong("total"); lack = o.optLong("lack");
        placed = o.has("lat"); lat = o.optDouble("lat") / 1e6; lon = o.optDouble("lon") / 1e6;
    }
    private static One[] all(JSONArray a) { One[] l = new One[a == null ? 0 : a.length()]; for (int i = 0; i < l.length; i++) l[i] = new One(a.optJSONObject(i)); return l; }

    boolean known() { return !here.id.isEmpty(); }
    /** A map is being written, so nothing else can be started */
    boolean busy() { return is("downloading", "verifying", "copying", "moving"); }
    boolean is(String... states) { for (String s : states) if (state.equals(s)) return true; return false; }
    /** A reason for the dot on the menu: a map here has a new version, or a download is running */
    boolean news() { boolean n = here.have && here.fresh || is("downloading"); for (One o : held) n |= o.have && o.fresh; return n; }
    /** When this changes, the map files are looked for again */
    String file() { StringBuilder b = new StringBuilder(); for (One o : held) b.append(o.id).append('/').append(o.date).append(o.in).append(' '); return b.toString(); }
}
