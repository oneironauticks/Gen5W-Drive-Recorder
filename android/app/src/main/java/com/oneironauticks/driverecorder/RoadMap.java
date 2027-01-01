package com.oneironauticks.driverecorder;

import org.mapsforge.core.model.LatLong;
import org.mapsforge.core.model.Tag;
import org.mapsforge.core.model.Tile;
import org.mapsforge.map.datastore.MapReadResult;
import org.mapsforge.map.datastore.Way;
import org.mapsforge.map.reader.MapFile;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads the shape of drivable roads from the offline map (OpenStreetMap). Opens the file separately from the drawing side (MapTiles), so neither waits for the other. */
abstract class RoadMap implements Road.Source, Follow.Source {
    private static final Set<String> CARS = new HashSet<>(Arrays.asList("motorway", "motorway_link", "trunk", "trunk_link", "primary", "primary_link", "secondary", "secondary_link",
            "tertiary", "tertiary_link", "unclassified", "residential"));

    /** The map files that contain this place or begin close to it. */
    abstract List<File> at(double lat, double lon);

    @Override public List<Road.Line> read(double lat, double lon, List<int[]> tiles) {
        List<Road.Line> all = new ArrayList<>();
        Set<Long> have = new HashSet<>();                      // the maps of two countries overlap a little at the border: each road only once
        for (File file : at(lat, lon)) {
            MapFile map = null; List<Road.Line> mine = new ArrayList<>();
            try {
                map = new MapFile(file);
                for (int[] t : tiles) {
                    Tile tile = new Tile(t[0], t[1], (byte) Road.ZOOM, 256);
                    MapReadResult r = map.supportsTile(tile) ? map.readMapData(tile) : null;
                    if (r != null) for (Way w : r.ways) add(w, mine);
                }
            } catch (RuntimeException e) { mine.clear(); }  // broken map: same as none
            finally { if (map != null) map.close(); }
            Set<Long> seen = new HashSet<>();
            for (Road.Line l : mine) { long k = 31L * Arrays.hashCode(l.lat) + Arrays.hashCode(l.lon); seen.add(k); if (!have.contains(k)) all.add(l); }
            have.addAll(seen);
        }
        return all;
    }

    private static void add(Way w, List<Road.Line> all) {
        boolean car = false, tunnel = false; int oneway = 0;
        for (Tag g : w.tags) {
            if (g.key.equals("highway")) car = CARS.contains(g.value);
            else if (g.key.equals("tunnel")) tunnel = !g.value.equals("no");
            else if (g.key.equals("oneway")) oneway = g.value.equals("-1") ? -1 : g.value.equals("yes") ? 1 : 0;
        }
        if (car) for (LatLong[] p : w.latLongs) {
            if (p.length < 2) continue;
            Road.Line l = new Road.Line();
            l.lat = new double[p.length]; l.lon = new double[p.length]; l.tunnel = tunnel; l.oneway = oneway;
            for (int i = 0; i < p.length; i++) { l.lat[i] = p[i].latitude; l.lon[i] = p[i].longitude; }
            all.add(l);
        }
    }

    // ---- all roads around a place (Streets) ----
    private static final double AROUND = 900;              // m to be read in each direction
    private static final int KEPT = 12;                    // map tiles read last that stay in memory
    private final ArrayDeque<Streets.Part> parts = new ArrayDeque<>();

    /** Takes the head unit up to a second where the map tiles are new. Not for the recorder's thread */
    @Override public Streets around(double lat, double lon) {
        double high = AROUND / 111195, wide = high / Math.cos(Math.toRadians(lat)); List<Streets.Part> all = new ArrayList<>(), fresh = new ArrayList<>();
        for (int x = Streets.tileX(lon - wide); x <= Streets.tileX(lon + wide); x++) for (int y = Streets.tileY(lat + high); y <= Streets.tileY(lat - high); y++) {
            Streets.Part p = null; for (Streets.Part q : parts) if (q.x == x && q.y == y) p = q;
            if (p == null) fresh.add(p = new Streets.Part(x, y)); else parts.remove(p);
            all.add(p);
        }
        if (!fresh.isEmpty()) for (File file : at(lat, lon)) read(file, fresh);
        for (Streets.Part p : all) if (p.roads > 0) parts.addFirst(p);       // an empty one may only mean that the map is not there yet
        while (parts.size() > KEPT) parts.removeLast();
        return new Streets(all, lat, lon);
    }
    private static void read(File file, List<Streets.Part> parts) {
        MapFile map = null;
        try {
            map = new MapFile(file);
            for (Streets.Part p : parts) {
                Tile tile = new Tile(p.x, p.y, (byte) Streets.ZOOM, 256); MapReadResult r = map.supportsTile(tile) ? map.readMapData(tile) : null;
                if (r != null) for (Way w : r.ways) add(w, p);
            }
        } catch (RuntimeException e) { /* broken map: goes on with what could be read */ }
        finally { if (map != null) map.close(); }
    }
    private static void add(Way w, Streets.Part all) {
        boolean car = false; int oneway = 0;
        for (Tag g : w.tags) {
            if (g.key.equals("area")) return;              // a square, not a road
            if (g.key.equals("highway")) { car = CARS.contains(g.value) || g.value.equals("living_street"); if (g.value.startsWith("motorway")) oneway = 1; }
        }
        if (!car) return;
        for (Tag g : w.tags) if (g.key.equals("oneway")) oneway = g.value.equals("-1") ? -1 : g.value.equals("yes") ? 1 : oneway;
        for (LatLong[] p : w.latLongs) { for (LatLong q : p) all.point(q.latitude, q.longitude); all.road(oneway); }
    }
}
