package com.oneironauticks.driverecorder;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Every map on the list, the way the screen for choosing maps (Order) walks through it: continents, the countries split into states or regions, and the maps. Read once, not on the screen thread */
final class World {
    static final class Area {
        final String path; private final String name, en; final List<Area> areas = new ArrayList<>(); final List<Region> maps = new ArrayList<>();
        Area(JSONObject o) throws JSONException { path = o.getString("path"); name = o.getString("name"); en = o.getString("en"); }
        String name() { return Lang.ko() ? name : en; }
        /** What a map is called in here, without the name of the country: Colorado, USA is Colorado under United States */
        String name(Region r) {
            String n = r.name(); if (Lang.ko()) return n.startsWith(name + " ") ? n.substring(name.length() + 1) : n;
            int k = n.lastIndexOf(", "); return k < 0 ? n : n.substring(0, k);
        }
        /** Every map in here, those of the split countries included */
        List<Region> all() { List<Region> l = new ArrayList<>(maps); for (Area a : areas) l.addAll(a.maps); return l; }
        private boolean holds(Set<String> ids) { for (Region r : all()) if (ids.contains(r.id)) return true; return false; }
    }
    private final List<Area> all = new ArrayList<>();

    World(Context c) {
        try (InputStream in = c.getAssets().open("map/areas.json")) {
            byte[] b = new byte[in.available()]; new DataInputStream(in).readFully(b); JSONArray a = new JSONArray(new String(b, "UTF-8"));
            for (int i = 0; i < a.length(); i++) { Area x = new Area(a.getJSONObject(i)); int k = x.path.lastIndexOf('/'); all.add(x); if (k > 0) area(x.path.substring(0, k)).areas.add(x); }
        } catch (IOException | JSONException x) { throw new RuntimeException(x); }
        for (Region r : Region.all(c)) area(r.path.substring(0, r.path.lastIndexOf('/'))).maps.add(r);
    }
    Area area(String path) { for (Area a : all) if (a.path.equals(path)) return a; return null; }

    /**
     * One page of the list, areas and maps (Area or Region). in = null is the first page: the country or continent we are in, then the continents.
     * What we are in comes first, the rest by name. The states of the country we are in are sorted by distance. near = ids of the maps of this place, spot = the position or null
     */
    List<Object> page(final Area in, final Set<String> near, final double[] spot) {
        final List<Object> l = new ArrayList<>(); List<Object> first = new ArrayList<>();
        if (in == null) for (Area a : all) { for (Region r : a.maps) if (near.contains(r.id) && !first.contains(a)) first.add(a); if (a.path.indexOf('/') < 0) l.add(a); }
        else { l.addAll(in.areas); l.addAll(in.maps); }
        l.removeAll(first);
        final Collator abc = Collator.getInstance(); final boolean close = in != null && spot != null && in.areas.isEmpty() && in.path.matches("russia|.+/.+") && in.holds(near);
        Collections.sort(l, new Comparator<Object>() { @Override public int compare(Object a, Object b) {
            boolean x = here(a, near), y = here(b, near); if (in != null && x != y) return x ? -1 : 1;
            return close ? Double.compare(((Region) a).far(spot[0], spot[1]), ((Region) b).far(spot[0], spot[1])) : abc.compare(name(a, in), name(b, in));
        } });
        l.addAll(0, first); return l;
    }
    /** Whether we are in this area or on this map */
    static boolean here(Object o, Set<String> near) { return o instanceof Area ? ((Area) o).holds(near) : near.contains(((Region) o).id); }
    static String name(Object o, Area in) { return o instanceof Area ? ((Area) o).name() : in.name((Region) o); }
}
