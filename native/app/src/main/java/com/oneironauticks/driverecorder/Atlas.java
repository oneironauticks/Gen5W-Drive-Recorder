package com.oneironauticks.driverecorder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One state of the maps: what MapUpdate sent, unpacked on the map thread. It never changes after that, so the screen thread only reads. */
final class Atlas {
    /** One map: the version here (date, size, when and from where it came, the version before), the version on the server (newDate, when it was checked), size of an unfinished download. For a stored one also what deleting it frees (bytes), its storage (in), whether we are inside it (near) and its place among the maps waiting to be downloaded, from 1 (next). One that only waits has 0 bytes */
    static final class One {
        final String id, name, in; final boolean have, fresh, usb, near; final long date, size, at, prev, newDate, checked, part, bytes; final int mb, next;
        One(JSONObject o) {
            id = o.optString("id"); name = o.optString("name"); have = o.has("date"); fresh = o.optBoolean("fresh"); usb = !o.optString("from").equals("wifi");
            date = o.optLong("date"); size = o.optLong("size"); at = o.optLong("at"); prev = o.optLong("prev"); newDate = o.optLong("newDate"); checked = o.optLong("checked"); part = o.optLong("part"); mb = o.optInt("mb");
            bytes = o.optLong("bytes"); in = o.optString("in"); near = o.optBoolean("near"); next = o.optInt("next");
        }
    }
    /** One place where maps are stored (bytes): free, the whole size, what our maps take, how large one more map may be */
    static final class Storage {
        final String name; final long free, total, maps, spare;
        Storage(JSONObject o) { name = o.optString("name"); free = o.optLong("free"); total = o.optLong("total"); maps = o.optLong("maps"); spare = o.optLong("spare"); }
    }
    /** The map of this place, or one of another place while it is being worked on (away). With an empty id the country is unknown (problem "") or not on the list ("place") */
    final One here; final One[] choices; final boolean away;
    /** The maps waiting to be downloaded, then everything else that takes up space. going = the waiting ones are downloaded by themselves, one after another */
    final One[] held; final boolean going; final Storage[] storages;
    /** Ids of the maps of this place, also while another map is being worked on. Empty if there has never been a position. spot = that position, or null */
    final Set<String> near = new HashSet<>(); final double[] spot;
    /** into = the storage chosen for new maps, "" for the one with more room. other = with the problem "space", the other storage if the map fits there */
    final String into, other;
    final boolean wifi, metered, usb, placed; final String state, problem; final long done, total, lack; final double lat, lon;

    Atlas(JSONObject o) {
        here = new One(o); choices = all(o.optJSONArray("choices")); held = all(o.optJSONArray("held"));
        JSONArray k = o.optJSONArray("storages"); storages = new Storage[k == null ? 0 : k.length()]; for (int i = 0; i < storages.length; i++) storages[i] = new Storage(k.optJSONObject(i));
        into = o.optString("into"); other = o.optString("other"); wifi = o.optBoolean("wifi"); metered = o.optBoolean("metered"); usb = o.optBoolean("usb"); state = o.optString("state"); problem = o.optString("problem"); done = o.optLong("done"); total = o.optLong("total"); lack = o.optLong("lack");
        away = o.optBoolean("away"); going = o.optBoolean("going"); JSONArray n = o.optJSONArray("near"), p = o.optJSONArray("spot"); for (int i = 0; n != null && i < n.length(); i++) near.add(n.optString(i)); spot = p == null ? null : new double[] { p.optDouble(0), p.optDouble(1) };
        placed = o.has("lat"); lat = o.optDouble("lat") / 1e6; lon = o.optDouble("lon") / 1e6;
    }
    private static One[] all(JSONArray a) { One[] l = new One[a == null ? 0 : a.length()]; for (int i = 0; i < l.length; i++) l[i] = new One(a.optJSONObject(i)); return l; }

    One held(String id) { for (One o : held) if (o.id.equals(id)) return o; return null; }
    /** How many maps are really here, and how many still have to come */
    int stored() { int n = 0; for (One o : held) if (o.bytes > 0) n++; return n; }
    int waiting() { int n = 0; for (One o : held) if (o.next > 0) n++; return n; }
    /** The storage the next map goes to if this much is left in each: the chosen one, or the one with more room. The same rule as in MapFiles */
    private int into(long[] left) { int to = 0; for (int i = 0; i < left.length; i++) if (into.isEmpty() ? left[i] > left[to] : storages[i].name.equals(into)) to = i; return to; }
    private long[] left() { long[] l = new long[storages.length]; for (int i = 0; i < l.length; i++) l[i] = storages[i].spare; return l; }
    /** The largest map that can be put in now, in bytes */
    long most() { long[] l = left(); return l.length == 0 ? 0 : l[into(l)]; }
    /** How many bytes are missing if maps of these sizes come after the ones that wait. 0 if everything fits */
    long lack(List<Long> sizes) {
        long[] l = left(); if (l.length == 0) return 0; long lack = 0;
        for (One o : held) if (o.next > 0) l[into(l)] -= Math.max(0, o.mb * 1000000L - o.part);
        for (long b : sizes) l[into(l)] -= b;
        for (long b : l) lack += Math.max(0, -b); return lack;
    }

    boolean known() { return !here.id.isEmpty(); }
    /** A map is being written, so nothing else can be started */
    boolean busy() { return is("downloading", "verifying", "copying", "moving"); }
    boolean is(String... states) { for (String s : states) if (state.equals(s)) return true; return false; }
    /** A reason for the dot on the menu: a map here has a new version, or a download is running */
    boolean news() { boolean n = here.have && here.fresh || is("downloading"); for (One o : held) n |= o.have && o.fresh; return n; }
    /** When this changes, the map files are looked for again */
    String file() { StringBuilder b = new StringBuilder(); for (One o : held) if (o.have) b.append(o.id).append('/').append(o.date).append(o.in).append(' '); return b.toString(); }
}
