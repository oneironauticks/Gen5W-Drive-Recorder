package com.oneironauticks.driverecorder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One state of the maps: what MapUpdate sent, unpacked on the map thread. It never changes after that, so the screen thread only reads. */
final class Atlas {
    /** One map: the version here (date, size, when and from where it came, the version before), the version on the server (newDate, when it was checked), size of an unfinished download. For a stored one also what deleting it frees (bytes), its storage (in), where a new file of it was begun (to), whether we are inside it (near) and its place, from 1, among the maps waiting to be downloaded (next) or copied from USB (copy). One that only waits has 0 bytes */
    static final class One {
        final String id, name, in, to; final boolean have, fresh, usb, near; final long date, size, at, prev, newDate, checked, part, bytes; final int mb, next, copy;
        One(JSONObject o) {
            id = o.optString("id"); name = o.optString("name"); have = o.has("date"); fresh = o.optBoolean("fresh"); usb = !o.optString("from").equals("wifi");
            date = o.optLong("date"); size = o.optLong("size"); at = o.optLong("at"); prev = o.optLong("prev"); newDate = o.optLong("newDate"); checked = o.optLong("checked"); part = o.optLong("part"); mb = o.optInt("mb");
            bytes = o.optLong("bytes"); in = o.optString("in"); to = o.optString("to"); near = o.optBoolean("near"); next = o.optInt("next"); copy = o.optInt("copy");
        }
    }
    /** One map on the USB drive. why = why it cannot be copied: "have" this version or a newer one is here, "cut" the file is not complete, "list" it is not on the list. "" = it can. The name of one that is not on the list is that of its file */
    static final class Found {
        final String id, name, why; final long size, date;
        Found(JSONObject o) { id = o.optString("id"); name = o.optString("name"); why = o.optString("why"); size = o.optLong("size"); date = o.optLong("date"); }
    }
    /** One place where maps are stored (bytes): free, the whole size, what our maps take, how large one more map may be (below 0 if something already uses what should stay free) */
    static final class Storage {
        final String name; final long free, total, maps, spare;
        Storage(JSONObject o) { name = o.optString("name"); free = o.optLong("free"); total = o.optLong("total"); maps = o.optLong("maps"); spare = o.optLong("spare"); }
    }
    /** What one storage will look like with more maps in it (bytes): our maps that stay, everything else that is there (other), what comes, the room for more maps (left), what should stay free for the car (kept), and how much of what comes does not fit (miss) */
    static final class Plan {
        final Storage in; final long other, kept; long maps, come, left, miss; private long room;
        Plan(Storage k) { in = k; maps = k.maps; other = Math.max(0, k.total - k.free - k.maps); kept = k.free - k.spare; room = k.spare; left = Math.max(0, room); }
        Plan add(long size) { come += size; room -= size; if (room < 0) { miss -= room; room = 0; } left = miss > 0 ? 0 : room; return this; }
        /** The old version is deleted once the new one is here. A storage that has run short is still shown as it was then, or else nobody could see why */
        private void back(long size) { room += size; if (miss == 0) { maps -= size; left = Math.max(0, room); } }
    }
    /** The map of this place, or one of another place while it is being worked on (away). With an empty id the country is unknown (problem "") or not on the list ("place") */
    final One here; final One[] choices; final boolean away;
    /** The maps on the USB drive, none if there is no drive. brought = how many were copied since a person asked, slip = why copying stopped: "usb" or "space" */
    final Found[] stick; final int brought; final String slip;
    /** The maps waiting to be copied or downloaded, then everything else that takes up space. going = the waiting ones are downloaded by themselves, one after another */
    final One[] held; final boolean going; final Storage[] storages;
    /** Ids of the maps of this place, also while another map is being worked on. Empty if there has never been a position. spot = that position, or null */
    final Set<String> near = new HashSet<>(); final double[] spot;
    /** into = the storage chosen for new maps, "" for the one with more room. other = with the problem "space", the other storage if the map fits there */
    final String into, other;
    final boolean wifi, metered, usb, placed; final String state, problem; final long done, total, lack; final double lat, lon;

    Atlas(JSONObject o) {
        here = new One(o); choices = all(o.optJSONArray("choices")); held = all(o.optJSONArray("held"));
        JSONArray k = o.optJSONArray("storages"); storages = new Storage[k == null ? 0 : k.length()]; for (int i = 0; i < storages.length; i++) storages[i] = new Storage(k.optJSONObject(i));
        JSONArray u = o.optJSONArray("stick"); stick = new Found[u == null ? 0 : u.length()]; for (int i = 0; i < stick.length; i++) stick[i] = new Found(u.optJSONObject(i)); brought = o.optInt("brought"); slip = o.optString("slip");
        into = o.optString("into"); other = o.optString("other"); wifi = o.optBoolean("wifi"); metered = o.optBoolean("metered"); usb = o.optBoolean("usb"); state = o.optString("state"); problem = o.optString("problem"); done = o.optLong("done"); total = o.optLong("total"); lack = o.optLong("lack");
        away = o.optBoolean("away"); going = o.optBoolean("going"); JSONArray n = o.optJSONArray("near"), p = o.optJSONArray("spot"); for (int i = 0; n != null && i < n.length(); i++) near.add(n.optString(i)); spot = p == null ? null : new double[] { p.optDouble(0), p.optDouble(1) };
        placed = o.has("lat"); lat = o.optDouble("lat") / 1e6; lon = o.optDouble("lon") / 1e6;
    }
    private static One[] all(JSONArray a) { One[] l = new One[a == null ? 0 : a.length()]; for (int i = 0; i < l.length; i++) l[i] = new One(a.optJSONObject(i)); return l; }

    One held(String id) { for (One o : held) if (o.id.equals(id)) return o; return null; }
    /** How many maps are really here, and how many still have to come */
    int stored() { int n = 0; for (One o : held) if (o.bytes > 0) n++; return n; }
    int waiting() { int n = 0; for (One o : held) if (o.next > 0) n++; return n; }
    /** How many maps still have to come from the USB drive, and how many on it are new here */
    int copying() { int n = 0; for (One o : held) if (o.copy > 0) n++; return n; }
    int fresh() { int n = 0; for (Found f : stick) { One o = held(f.id); if (f.why.isEmpty() && (o == null || o.copy == 0)) n++; } return n; }
    /** The storage the next map goes to: the chosen one, or the one with more room left. The same rule as in MapFiles */
    private Plan into(Plan[] l) { Plan to = l[0]; for (Plan p : l) if (into.isEmpty() ? p.room > to.room : p.in.name.equals(into)) to = p; return to; }
    private static Plan at(Plan[] l, String storage) { for (Plan p : l) if (p.in.name.equals(storage)) return p; return null; }
    private Plan[] empty() { Plan[] l = new Plan[storages.length]; for (int i = 0; i < l.length; i++) l[i] = new Plan(storages[i]); return l; }
    /** The largest map that can be put in now, in bytes */
    long most() { Plan[] l = empty(); return l.length == 0 ? 0 : into(l).left; }
    /** The storages once these maps (id and size) have come, in this order, after the one being worked on and the ones that wait */
    Plan[] plan(Map<String, Long> more) {
        Plan[] l = empty(); if (l.length == 0) return l;
        One now = busy() ? held(here.id) : null; if (now != null) rest(l, now, total > 0 ? total : now.mb * 1000000L, done, is("moving") ? across(l, now.in) : into(l));
        for (One o : held) if (o != now && o.copy > 0) add(l, o, o.mb * 1000000L); else if (o != now && o.next > 0) rest(l, o, o.mb * 1000000L, o.part, into(l));
        for (Map.Entry<String, Long> e : more.entrySet()) add(l, held(e.getKey()), e.getValue());
        return l;
    }
    /** A new map comes, and its old version goes */
    private void add(Plan[] l, One old, long size) { into(l).add(size); back(l, old); }
    /** The rest of a map goes where it was begun. If it does not fit there but in next, MapUpdate deletes what there is of it and begins again */
    private void rest(Plan[] l, One o, long size, long done, Plan next) {
        Plan to = at(l, o.to); if (to == null && done >= size) return;          // it has just taken its place
        if (to != null && (to.room >= size - done || next.room < size)) to.add(Math.max(0, size - done)); else { next.add(size); if (to != null) to.back(done); }
        back(l, o);
    }
    private static Plan across(Plan[] l, String storage) { return l[l.length - 1].in.name.equals(storage) ? l[0] : l[l.length - 1]; }
    private static void back(Plan[] l, One old) { Plan p = old == null || !old.have ? null : at(l, old.in); if (p != null) p.back(old.size); }
    /** The storages with what waits. If there was no room for a map, it is in there too, so that one can see why */
    Plan[] plan() {
        Plan[] l = plan(Collections.<String, Long>emptyMap()); if (l.length == 0 || busy() || lack <= 0 || !slip.equals("space") && !problem.equals("space")) return l;
        Plan to = null; for (Plan p : l) if (p.miss > 0) to = p; if (to == null) { to = into(l); to.add(to.left); } to.miss = lack; to.left = 0; return l;
    }
    /** How many bytes are missing if these maps come too. 0 if everything fits */
    long lack(Map<String, Long> more) { long n = 0; for (Plan p : plan(more)) n += p.miss; return n; }

    boolean known() { return !here.id.isEmpty(); }
    /** A map is being written, so nothing else can be started */
    boolean busy() { return is("downloading", "verifying", "copying", "moving"); }
    boolean is(String... states) { for (String s : states) if (state.equals(s)) return true; return false; }
    /** A reason for the dot on the menu: a map here has a new version, or a download is running */
    boolean news() { boolean n = here.have && here.fresh || is("downloading"); for (One o : held) n |= o.have && o.fresh; return n; }
    /** When this changes, the map files are looked for again */
    String file() { StringBuilder b = new StringBuilder(); for (One o : held) if (o.have) b.append(o.id).append('/').append(o.date).append(o.in).append(' '); return b.toString(); }
}
